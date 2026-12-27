//! `GtkGLArea` под прозрачной страницей WebKitGTK: одинаково на X11 и Wayland, где чужое окно внутрь не вставить.
//! Устройство подсмотрено у Kiro (MIT, github.com/WatchKiro/kiro, `media/mpv/linux.rs`).
//!
//! ```text
//! GtkOverlay
//! ├── GtkLayout → GtkGLArea  сюда рисует mpv
//! └── WebKitWebView          прозрачная страница
//! ```
//! `GtkLayout`, а не `GtkFixed`: тот просит у окна места не меньше картинки, и окно нельзя было бы уменьшить.
use crate::{mpv::{Mpv, Render}, pixels};
use gtk::{gdk, glib, prelude::*};
use skmate_types::{journal::note, player::Place};
use std::cell::{Cell, RefCell};
use std::ffi::{CStr, c_char, c_int, c_void};
use std::rc::Rc;
use std::sync::{Arc, OnceLock, atomic::{AtomicBool, Ordering}};

unsafe extern "C" {
    fn dlopen(name: *const c_char, flags: c_int) -> *mut c_void;
    fn dlsym(library: *mut c_void, name: *const c_char) -> *mut c_void;
}
type Find = unsafe extern "C" fn(*const c_char) -> *mut c_void;

thread_local! {
    static AREA: RefCell<Option<(gtk::GLArea, gtk::Layout)>> = const { RefCell::new(None) };
    static LAST: Cell<Option<Place>> = const { Cell::new(None) };
}

/// OpenGL на Wayland ищется через EGL, на X11 GTK 3 рисует через GLX.
fn finder(wayland: bool) -> Option<Find> {
    static FOUND: OnceLock<Option<Find>> = OnceLock::new();
    let egl = (c"libEGL.so.1", c"eglGetProcAddress");
    let glx = (c"libGL.so.1", c"glXGetProcAddressARB");
    *FOUND.get_or_init(|| {
        let order = if wayland { vec![egl] } else { vec![glx, egl] };
        order.into_iter().find_map(|(library, name)| unsafe {
            let l = dlopen(library.as_ptr(), 2);
            let p = if l.is_null() { l } else { dlsym(l, name.as_ptr()) };
            (!p.is_null()).then(|| std::mem::transmute::<*mut c_void, Find>(p))
        })
    })
}

fn display(d: &gdk::Display) -> (bool, Option<(c_int, *mut c_void)>) {
    use glib::translate::ToGlibPtr;
    let wayland = d.type_().name() == "GdkWaylandDisplay";
    let name = if wayland { c"gdk_wayland_display_get_wl_display" } else { c"gdk_x11_display_get_xdisplay" };
    unsafe {
        let p = dlsym(std::ptr::null_mut(), name.as_ptr());
        if p.is_null() {
            return (wayland, None);
        }
        let get: unsafe extern "C" fn(*mut c_void) -> *mut c_void = std::mem::transmute(p);
        let raw: *mut gdk::ffi::GdkDisplay = d.to_glib_none().0;
        (wayland, Some((if wayland { 9 } else { 8 }, get(raw.cast()))))
    }
}

/// Рисует процессор, а не видеокарта: виртуальная машина или нет драйвера. Зовётся при текущем контексте OpenGL.
fn software(find: Find) -> bool {
    unsafe {
        let p = find(c"glGetString".as_ptr());
        if p.is_null() {
            return false;
        }
        let get: unsafe extern "C" fn(u32) -> *const c_char = std::mem::transmute(p);
        let name = get(0x1F01); // GL_RENDERER
        if name.is_null() {
            return false;
        }
        let name = CStr::from_ptr(name).to_string_lossy();
        note("video", &format!("OpenGL: {name}"));
        ["llvmpipe", "softpipe", "swrast"].iter().any(|s| name.contains(s))
    }
}

/// Есть ли у системы видеокарта, на которой можно рисовать.
pub fn has_gpu() -> bool {
    std::fs::read_dir("/dev/dri").is_ok_and(|d| d.flatten().any(|f| f.file_name().to_string_lossy().starts_with("renderD")))
}

pub fn options() -> Vec<(&'static str, String)> {
    let mut all = vec![("vo", "libmpv".to_owned())];
    if !has_gpu() {
        // Виртуальная машина или нет драйвера: простой рендер и никаких поисков аппаратного декодера.
        all.extend([("gpu-dumb-mode", "yes".into()), ("hwdec", "no".into()), ("gpu-hwdec-interop", "no".into())]);
    }
    all
}

/// Только в главном потоке GTK. Второй раз за жизнь программы не зовётся.
pub fn install(view: &webkit2gtk::WebView, mpv: Arc<Mpv>) -> Result<(), String> {
    let parent = view.parent().and_then(|p| p.downcast::<gtk::Box>().ok()).ok_or("страница не в GtkBox")?;
    let (overlay, under, area) = (gtk::Overlay::new(), gtk::Layout::new(gtk::Adjustment::NONE, gtk::Adjustment::NONE), gtk::GLArea::new());
    overlay.add(&under);
    parent.remove(view);
    overlay.add_overlay(view);
    parent.pack_start(&overlay, true, true, 0);
    area.set_auto_render(false);
    area.set_can_focus(false);
    area.set_size_request(16, 9);
    under.put(&area, 0, 0);
    let wide = Cell::new(0);
    under.connect_size_allocate(move |_, a| {
        // Посреди раскладки детей не двигают: сразу после неё.
        if wide.replace(a.width()) != a.width() {
            glib::idle_add_local_once(follow);
        }
    });

    let render: Rc<RefCell<Option<Render>>> = Rc::default();
    let (slot, made) = (render.clone(), render.clone());
    area.connect_realize(move |a| {
        a.make_current();
        let (wayland, shown) = display(&a.display());
        let Some(find) = finder(wayland) else { return note("video", "нет OpenGL") };
        // Дисплей нужен mpv только для аппаратного декодирования, без видеокарты его быть не может.
        let shown = if software(find) { None } else { shown };
        let queued = Arc::new(AtomicBool::new(false));
        let wake = move || {
            if queued.swap(true, Ordering::AcqRel) {
                return;
            }
            let queued = queued.clone();
            glib::MainContext::default().invoke(move || {
                queued.store(false, Ordering::Release);
                AREA.with_borrow(|a| a.iter().for_each(|(a, _)| a.queue_render()));
            });
        };
        let made = Render::new(&mpv, Box::new(move |n: &CStr| unsafe { find(n.as_ptr()) }), shown, Box::new(wake));
        if let Err(e) = &made {
            note("video", e);
        }
        *slot.borrow_mut() = made.ok();
    });
    let slot = render.clone();
    area.connect_unrealize(move |a| {
        a.make_current();
        slot.borrow_mut().take();
    });
    area.connect_render(move |a, _| {
        if let (Some(r), Some(find)) = (&*render.borrow(), finder(false)) {
            let mut fbo: c_int = 0;
            unsafe {
                let get: unsafe extern "C" fn(u32, *mut c_int) = std::mem::transmute(find(c"glGetIntegerv".as_ptr()));
                get(0x8CA6, &mut fbo); // GL_FRAMEBUFFER_BINDING
            }
            let k = a.scale_factor();
            r.draw(fbo, a.allocated_width() * k, a.allocated_height() * k);
        }
        glib::Propagation::Stop
    });
    AREA.set(Some((area.clone(), under)));
    overlay.show_all();
    area.realize();
    view.grab_focus();
    if made.borrow().is_some() { Ok(()) } else { Err("не удалось включить вывод видео: нет OpenGL".into()) }
}

/// Только в главном потоке GTK.
pub fn place(p: Place) {
    LAST.set(Some(p));
    follow();
}

/// Место задано долями: у окна другого размера точки другие.
fn follow() {
    AREA.with_borrow(|a| {
        if let (Some((area, under)), Some(p)) = (a, LAST.get()) {
            let (x, y, w, h) = pixels(p, under.allocated_width());
            under.move_(area, x, y);
            area.set_size_request(w, h);
        }
    });
}
