//! libmpv через загрузку библиотеки на ходу: без mpv.lib и без сборочных зависимостей.
use std::ffi::{CStr, CString, c_char, c_int, c_void};
use std::sync::Arc;

pub type Handle = *mut c_void;
pub type RenderCtx = *mut c_void;

#[repr(C)]
pub struct Event { pub event_id: c_int, pub error: c_int, pub reply_userdata: u64, pub data: *mut c_void }
#[repr(C)]
pub struct Param { pub kind: c_int, pub data: *mut c_void }
#[repr(C)]
pub struct GlInit { pub get_proc_address: unsafe extern "C" fn(*mut c_void, *const c_char) -> *mut c_void, pub ctx: *mut c_void }
#[repr(C)]
pub struct Fbo { pub fbo: c_int, pub w: c_int, pub h: c_int, pub internal_format: c_int }

pub const EV_SHUTDOWN: c_int = 1;
pub const EV_LOG: c_int = 2;
pub const EV_END_FILE: c_int = 7;
pub const EV_FILE_LOADED: c_int = 8;
pub const EV_RESTART: c_int = 21;

macro_rules! api { ($($name:ident: fn($($a:ty),*) $(-> $r:ty)?;)*) => {
    struct Api { $($name: unsafe extern "C" fn($($a),*) $(-> $r)?,)* _lib: libloading::Library }
    impl Api { unsafe fn load(lib: libloading::Library) -> Result<Self, libloading::Error> { unsafe {
        Ok(Self { $($name: *lib.get(concat!(stringify!($name), "\0").as_bytes())?,)* _lib: lib }) } } }
} }
api! {
    mpv_create: fn() -> Handle;
    mpv_initialize: fn(Handle) -> c_int;
    mpv_terminate_destroy: fn(Handle);
    mpv_set_option_string: fn(Handle, *const c_char, *const c_char) -> c_int;
    mpv_set_property_string: fn(Handle, *const c_char, *const c_char) -> c_int;
    mpv_get_property_string: fn(Handle, *const c_char) -> *mut c_char;
    mpv_free: fn(*mut c_void);
    mpv_command: fn(Handle, *mut *const c_char) -> c_int;
    mpv_wait_event: fn(Handle, f64) -> *mut Event;
    mpv_request_log_messages: fn(Handle, *const c_char) -> c_int;
    mpv_render_context_create: fn(*mut RenderCtx, Handle, *mut Param) -> c_int;
    mpv_render_context_set_update_callback: fn(RenderCtx, Option<unsafe extern "C" fn(*mut c_void)>, *mut c_void);
    mpv_render_context_render: fn(RenderCtx, *mut Param) -> c_int;
    mpv_render_context_update: fn(RenderCtx) -> u64;
    mpv_render_context_report_swap: fn(RenderCtx);
    mpv_render_context_free: fn(RenderCtx);
}

pub struct Mpv { api: Arc<Api>, h: Handle }
unsafe impl Send for Mpv {}
unsafe impl Sync for Mpv {}

fn open() -> Result<libloading::Library, String> {
    let names: &[&str] = if cfg!(windows) { &["libmpv-2.dll", "mpv-2.dll"] } else { &["libmpv.so.2", "libmpv.so"] };
    let dir = std::env::current_exe().ok().and_then(|p| p.parent().map(|p| p.to_path_buf()));
    let mut why = String::new();
    for n in names {
        for p in dir.iter().map(|d| d.join(n)).chain([std::path::PathBuf::from(n)]) {
            match unsafe { libloading::Library::new(&p) } { Ok(l) => return Ok(l), Err(e) => why = e.to_string() }
        }
    }
    Err(why)
}

impl Mpv {
    pub fn new(options: &[(&str, &str)]) -> Result<Self, String> {
        let api = Arc::new(unsafe { Api::load(open()?) }.map_err(|e| e.to_string())?);
        #[cfg(unix)] unsafe {
            unsafe extern "C" { fn setlocale(c: c_int, l: *const c_char) -> *mut c_char; }
            setlocale(1, c"C".as_ptr()); // LC_NUMERIC: mpv отказывается запускаться с запятой в числах
        }
        let h = unsafe { (api.mpv_create)() };
        if h.is_null() { return Err("mpv_create".into()); }
        let m = Self { api, h };
        for (k, v) in options {
            let r = m.option(k, v);
            if r < 0 { eprintln!("mpv: {k}={v}: {r}"); }
        }
        let r = unsafe { (m.api.mpv_initialize)(m.h) };
        if r < 0 { return Err(format!("mpv_initialize {r}")); }
        unsafe { (m.api.mpv_request_log_messages)(m.h, c"warn".as_ptr()) };
        Ok(m)
    }
    fn option(&self, k: &str, v: &str) -> c_int {
        let (k, v) = (CString::new(k).unwrap(), CString::new(v).unwrap());
        unsafe { (self.api.mpv_set_option_string)(self.h, k.as_ptr(), v.as_ptr()) }
    }
    pub fn set(&self, k: &str, v: &str) -> c_int {
        let (k, v) = (CString::new(k).unwrap(), CString::new(v).unwrap());
        unsafe { (self.api.mpv_set_property_string)(self.h, k.as_ptr(), v.as_ptr()) }
    }
    pub fn get(&self, k: &str) -> Option<String> {
        let k = CString::new(k).unwrap();
        unsafe {
            let p = (self.api.mpv_get_property_string)(self.h, k.as_ptr());
            if p.is_null() { return None; }
            let s = CStr::from_ptr(p).to_string_lossy().into_owned();
            (self.api.mpv_free)(p.cast());
            Some(s)
        }
    }
    pub fn command(&self, args: &[&str]) -> c_int {
        let c: Vec<CString> = args.iter().map(|a| CString::new(*a).unwrap()).collect();
        let mut p: Vec<*const c_char> = c.iter().map(|a| a.as_ptr()).chain([std::ptr::null()]).collect();
        unsafe { (self.api.mpv_command)(self.h, p.as_mut_ptr()) }
    }
    /// Номер события и текст журнала, если это журнал.
    pub fn wait(&self, seconds: f64) -> (c_int, Option<String>) {
        #[repr(C)] struct Log { prefix: *const c_char, level: *const c_char, text: *const c_char }
        #[repr(C)] struct End { reason: c_int, error: c_int }
        unsafe {
            let e = &*(self.api.mpv_wait_event)(self.h, seconds);
            let text = match e.event_id {
                EV_LOG => { let l = &*(e.data as *const Log); Some(format!("{}: {}", CStr::from_ptr(l.prefix).to_string_lossy(), CStr::from_ptr(l.text).to_string_lossy().trim())) }
                EV_END_FILE => { let l = &*(e.data as *const End); Some(format!("reason {} error {}", l.reason, l.error)) }
                _ => None,
            };
            (e.event_id, text)
        }
    }
    /// Что сейчас играет: для замеров.
    pub fn facts(&self) -> String {
        ["hwdec-current", "video-codec", "width", "height", "estimated-vf-fps", "frame-drop-count", "decoder-frame-drop-count", "vo-delayed-frame-count", "current-vo", "current-gpu-context", "time-pos", "mpv-version"]
            .iter().map(|k| format!("{k}={}", self.get(k).unwrap_or_default())).collect::<Vec<_>>().join("; ")
    }
}
impl Drop for Mpv { fn drop(&mut self) { unsafe { (self.api.mpv_terminate_destroy)(self.h) } } }

/// Рисование в чужой OpenGL.
pub struct Render { api: Arc<Api>, ctx: RenderCtx, _get: Box<dyn Fn(&CStr) -> *const c_void> , _wake: Box<Box<dyn Fn() + Send + Sync>> }
type Get = Box<dyn Fn(&CStr) -> *const c_void>;
unsafe extern "C" fn proc(ctx: *mut c_void, name: *const c_char) -> *mut c_void { unsafe { (*(ctx as *const Get))(CStr::from_ptr(name)) as *mut c_void } }
unsafe extern "C" fn woke(ctx: *mut c_void) { unsafe { (*(ctx as *const Box<dyn Fn() + Send + Sync>))() } }

impl Render {
    /// `display`: 8 = X11, 9 = Wayland и указатель. Контекст OpenGL должен быть текущим.
    pub fn new(mpv: &Mpv, get: Get, display: Option<(c_int, *mut c_void)>, wake: Box<dyn Fn() + Send + Sync>) -> Result<Self, String> {
        let get = Box::new(get);
        let mut init = GlInit { get_proc_address: proc, ctx: &*get as *const Get as *mut c_void };
        let mut p = vec![Param { kind: 1, data: c"opengl".as_ptr() as *mut c_void }, Param { kind: 2, data: (&raw mut init).cast() }];
        if let Some((k, d)) = display { p.push(Param { kind: k, data: d }); }
        p.push(Param { kind: 0, data: std::ptr::null_mut() });
        let mut ctx = std::ptr::null_mut();
        let r = unsafe { (mpv.api.mpv_render_context_create)(&mut ctx, mpv.h, p.as_mut_ptr()) };
        if r < 0 { return Err(format!("render_context_create {r}")); }
        let wake = Box::new(wake);
        unsafe { (mpv.api.mpv_render_context_set_update_callback)(ctx, Some(woke), &*wake as *const Box<dyn Fn() + Send + Sync> as *mut c_void) };
        let keep: Box<dyn Fn(&CStr) -> *const c_void> = Box::new(move |n| get(n));
        Ok(Self { api: mpv.api.clone(), ctx, _get: keep, _wake: wake })
    }
    pub fn update(&self) -> bool { unsafe { (self.api.mpv_render_context_update)(self.ctx) & 1 != 0 } }
    pub fn draw(&self, fbo: c_int, w: c_int, h: c_int, flip: bool) {
        let mut f = Fbo { fbo, w, h, internal_format: 0 };
        let mut y: c_int = flip as c_int;
        let mut block: c_int = 0;
        let mut p = [Param { kind: 3, data: (&raw mut f).cast() }, Param { kind: 4, data: (&raw mut y).cast() }, Param { kind: 12, data: (&raw mut block).cast() }, Param { kind: 0, data: std::ptr::null_mut() }];
        unsafe { (self.api.mpv_render_context_render)(self.ctx, p.as_mut_ptr()) };
    }
    pub fn swapped(&self) { unsafe { (self.api.mpv_render_context_report_swap)(self.ctx) } }
}
impl Drop for Render { fn drop(&mut self) { unsafe { (self.api.mpv_render_context_free)(self.ctx) } } }
