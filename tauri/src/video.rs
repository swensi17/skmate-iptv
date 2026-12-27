use mpvlib::Mpv;
use std::sync::Arc;
use tauri::WebviewWindow;

fn listen(mpv: Arc<Mpv>, window: WebviewWindow) {
    std::thread::spawn(move || loop {
        let (id, text) = mpv.wait(1.0);
        match id {
            mpvlib::EV_RESTART => { crate::mark("restart", &mpv.facts()); let _ = window.eval("window.__mpv('ready')"); }
            mpvlib::EV_END_FILE => { crate::mark("end", &text.unwrap_or_default()); let _ = window.eval("window.__mpv('end','')"); }
            mpvlib::EV_LOG => crate::mark("mpv", &text.unwrap_or_default()),
            mpvlib::EV_SHUTDOWN => return,
            _ => if let Some(t) = mpv.get("time-pos") { let _ = window.eval(format!("window.__mpv('time',{t})")); },
        }
    });
}

#[cfg(windows)]
mod os {
    use super::*;
    use windows::Win32::{Foundation::*, Graphics::Gdi::*, System::LibraryLoader::GetModuleHandleW, UI::WindowsAndMessaging::*};
    use windows::core::w;

    pub struct Video { pub mpv: Arc<Mpv>, host: isize, child: isize }
    unsafe extern "system" fn proc(h: HWND, m: u32, w: WPARAM, l: LPARAM) -> LRESULT { unsafe { DefWindowProcW(h, m, w, l) } }

    impl Video {
        pub fn new(window: &WebviewWindow) -> Result<Self, String> {
            let top = window.hwnd().map_err(|e| e.to_string())?.0 as isize;
            let (tx, rx) = std::sync::mpsc::channel();
            window.run_on_main_thread(move || { let _ = tx.send(unsafe { create(HWND(top as *mut _)) }.map_err(|e| e.to_string())); }).map_err(|e| e.to_string())?;
            let (host, child) = rx.recv().map_err(|e| e.to_string())??;
            let vo = std::env::var("PROBA_VO").unwrap_or("gpu-next".into());
            let mpv = Arc::new(Mpv::new(&[("wid", &child.to_string()), ("vo", &vo), ("gpu-context", "d3d11"), ("hwdec", "auto-safe"),
                ("force-window", "no"), ("input-cursor", "no"), ("input-default-bindings", "no"), ("osc", "no"), ("keep-open", "yes"), ("cache", "yes"), ("demuxer-max-bytes", "32MiB"), ("demuxer-max-back-bytes", "8MiB")])?);
            listen(mpv.clone(), window.clone());
            Ok(Self { mpv, host, child })
        }
        /// Место картинки в кадре шириной 1920, как его считает страница.
        pub fn rect(&self, _w: &WebviewWindow, x: f64, y: f64, w: f64, h: f64) {
            unsafe {
                let mut r = RECT::default();
                let _ = GetClientRect(HWND(self.host as *mut _), &mut r);
                let k = r.right as f64 / 1920.0;
                let p = |v: f64| (v * k).round() as i32;
                let _ = SetWindowPos(HWND(self.child as *mut _), Some(HWND_BOTTOM), p(x), p(y), p(w), p(h), SWP_NOACTIVATE | SWP_ASYNCWINDOWPOS);
            }
        }
    }
    unsafe fn create(top: HWND) -> windows::core::Result<(isize, isize)> {
        unsafe {
            let host = FindWindowExW(Some(top), None, w!("WRY_WEBVIEW"), None).unwrap_or(top);
            let inst = GetModuleHandleW(None)?;
            let class = WNDCLASSEXW { cbSize: size_of::<WNDCLASSEXW>() as u32, lpfnWndProc: Some(proc), hInstance: inst.into(), hbrBackground: HBRUSH(GetStockObject(BLACK_BRUSH).0), lpszClassName: w!("SkMateVideo"), ..Default::default() };
            RegisterClassExW(&class);
            let child = CreateWindowExW(WS_EX_NOPARENTNOTIFY, w!("SkMateVideo"), None, WS_CHILD | WS_VISIBLE | WS_DISABLED | WS_CLIPCHILDREN, 0, 0, 16, 9, Some(host), None, Some(inst.into()), None)?;
            SetWindowPos(child, Some(HWND_BOTTOM), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE)?;
            crate::mark("host", if host == top { "top" } else { "wry" });
            Ok((host.0 as isize, child.0 as isize))
        }
    }
}

#[cfg(target_os = "linux")]
mod os {
    use super::*;
    use gtk::{gdk, glib, prelude::*};
    use mpvlib::Render;
    use std::{cell::RefCell, ffi::{CStr, c_char, c_int, c_void}, rc::Rc};
    use webkit2gtk::WebViewExt;

    unsafe extern "C" { fn dlopen(n: *const c_char, f: c_int) -> *mut c_void; fn dlsym(h: *mut c_void, n: *const c_char) -> *mut c_void; }
    type Loader = unsafe extern "C" fn(*const c_char) -> *mut c_void;
    thread_local! { static AREA: RefCell<Option<(gtk::GLArea, gtk::Fixed)>> = const { RefCell::new(None) }; }

    fn loader(wayland: bool) -> Option<Loader> {
        let egl = (c"libEGL.so.1", c"eglGetProcAddress"); let glx = (c"libGL.so.1", c"glXGetProcAddressARB");
        (if wayland { vec![egl] } else { vec![glx, egl] }).into_iter().find_map(|(l, s)| unsafe {
            let h = dlopen(l.as_ptr(), 2); if h.is_null() { return None; }
            let p = dlsym(h, s.as_ptr()); (!p.is_null()).then(|| std::mem::transmute::<*mut c_void, Loader>(p)) })
    }
    fn display(d: &gdk::Display) -> (bool, Option<(c_int, *mut c_void)>) {
        use glib::translate::ToGlibPtr;
        let wl = d.type_().name() == "GdkWaylandDisplay";
        let sym = if wl { c"gdk_wayland_display_get_wl_display" } else { c"gdk_x11_display_get_xdisplay" };
        unsafe {
            let p = dlsym(std::ptr::null_mut(), sym.as_ptr()); if p.is_null() { return (wl, None); }
            let f: unsafe extern "C" fn(*mut c_void) -> *mut c_void = std::mem::transmute(p);
            let raw: *mut gdk::ffi::GdkDisplay = d.to_glib_none().0;
            (wl, Some((if wl { 9 } else { 8 }, f(raw.cast()))))
        }
    }

    pub struct Video { pub mpv: Arc<Mpv> }
    impl Video {
        pub fn new(window: &WebviewWindow) -> Result<Self, String> {
            let mpv = Arc::new(Mpv::new(&[("vo", "libmpv"), ("hwdec", "auto-safe"), ("osc", "no"), ("keep-open", "yes"), ("cache", "yes"), ("demuxer-max-bytes", "32MiB"), ("demuxer-max-back-bytes", "8MiB"),
                ("gpu-dumb-mode", if std::env::var("PROBA_SOFT").is_ok() { "yes" } else { "auto" })])?);
            let m = mpv.clone();
            let (tx, rx) = std::sync::mpsc::channel();
            window.with_webview(move |p| { let _ = tx.send(install(p.inner(), m)); }).map_err(|e| e.to_string())?;
            rx.recv().map_err(|e| e.to_string())??;
            listen(mpv.clone(), window.clone());
            Ok(Self { mpv })
        }
        pub fn rect(&self, w: &WebviewWindow, x: f64, y: f64, ww: f64, h: f64) {
            let _ = w.run_on_main_thread(move || AREA.with(|a| if let Some((area, fixed)) = &*a.borrow() {
                let k = fixed.allocated_width() as f64 / 1920.0;
                let p = |v: f64| (v * k).round() as i32;
                fixed.move_(area, p(x), p(y)); area.set_size_request(p(ww), p(h));
            }));
        }
    }
    fn install(view: webkit2gtk::WebView, mpv: Arc<Mpv>) -> Result<(), String> {
        let parent = view.parent().ok_or("нет родителя")?.downcast::<gtk::Box>().map_err(|_| "страница не в GtkBox")?;
        let (fixed, overlay, area) = (gtk::Fixed::new(), gtk::Overlay::new(), gtk::GLArea::new());
        overlay.add(&fixed); parent.remove(&view); overlay.add_overlay(&view); parent.pack_start(&overlay, true, true, 0);
        area.set_auto_render(false); area.set_can_focus(false); area.set_size_request(16, 9);
        fixed.put(&area, 0, 0);
        view.set_background_color(&gdk::RGBA::new(0., 0., 0., 0.));
        let render: Rc<RefCell<Option<Render>>> = Default::default();
        let r = render.clone();
        area.connect_realize(move |a| {
            a.make_current();
            let (wl, d) = display(&a.display());
            let Some(load) = loader(wl) else { crate::mark("gl", "нет загрузчика"); return };
            let queued = Arc::new(std::sync::atomic::AtomicBool::new(false));
            let made = Render::new(&mpv, Box::new(move |n: &CStr| unsafe { load(n.as_ptr()) as *const c_void }), d, Box::new(move || {
                if queued.swap(true, std::sync::atomic::Ordering::AcqRel) { return; }
                let q = queued.clone();
                glib::MainContext::default().invoke(move || { q.store(false, std::sync::atomic::Ordering::Release); AREA.with(|a| if let Some((a, _)) = &*a.borrow() { a.queue_render(); }) });
            }));
            crate::mark("gl", &format!("wayland={wl} {:?}", made.as_ref().err()));
            *r.borrow_mut() = made.ok();
        });
        area.connect_render(move |a, _| {
            if let Some(r) = &*render.borrow() {
                r.update();
                let get: unsafe extern "C" fn(u32, *mut c_int) = unsafe { std::mem::transmute(loader(display(&a.display()).0).unwrap()(c"glGetIntegerv".as_ptr())) };
                let mut fbo = 0; unsafe { get(0x8CA6, &mut fbo) };
                let k = a.scale_factor();
                r.draw(fbo, a.allocated_width() * k, a.allocated_height() * k, true);
                r.swapped();
            }
            glib::Propagation::Stop
        });
        AREA.with(|a| *a.borrow_mut() = Some((area, fixed)));
        overlay.show_all(); view.grab_focus();
        Ok(())
    }
}
pub use os::Video;
