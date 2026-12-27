//! libmpv, загруженная на ходу: ни mpv.lib, ни заголовков для сборки не нужно.
use std::ffi::{CStr, CString, c_char, c_int, c_void};
use std::sync::Arc;

type Handle = *mut c_void;

#[repr(C)]
struct RawEvent {
    id: c_int,
    error: c_int,
    reply: u64,
    data: *mut c_void,
}
#[repr(C)]
struct RawProperty {
    name: *const c_char,
    format: c_int,
    data: *mut c_void,
}
#[repr(C)]
struct RawLog {
    prefix: *const c_char,
    level: *const c_char,
    text: *const c_char,
    number: c_int,
}
#[repr(C)]
struct RawEnd {
    reason: c_int,
    error: c_int,
    entry: i64,
    /// Чем заменён адрес, который оказался списком.
    instead: i64,
}
#[repr(C)]
struct Node {
    value: u64,
    format: c_int,
}
#[repr(C)]
struct NodeList {
    len: c_int,
    values: *const Node,
    keys: *const *const c_char,
}
#[repr(C)]
#[cfg_attr(windows, allow(dead_code))]
struct Param {
    kind: c_int,
    data: *mut c_void,
}

macro_rules! api { ($($name:ident: fn($($a:ty),*) $(-> $r:ty)?;)*) => {
    struct Api { $($name: unsafe extern "C" fn($($a),*) $(-> $r)?,)* _library: libloading::Library }
    impl Api {
        unsafe fn load(library: libloading::Library) -> Result<Self, libloading::Error> {
            unsafe { Ok(Self { $($name: *library.get(concat!(stringify!($name), "\0").as_bytes())?,)* _library: library }) }
        }
    }
} }
api! {
    mpv_create: fn() -> Handle;
    mpv_initialize: fn(Handle) -> c_int;
    mpv_terminate_destroy: fn(Handle);
    mpv_error_string: fn(c_int) -> *const c_char;
    mpv_set_option_string: fn(Handle, *const c_char, *const c_char) -> c_int;
    mpv_set_property_string: fn(Handle, *const c_char, *const c_char) -> c_int;
    mpv_get_property_string: fn(Handle, *const c_char) -> *mut c_char;
    mpv_observe_property: fn(Handle, u64, *const c_char, c_int) -> c_int;
    mpv_free: fn(*mut c_void);
    mpv_free_node_contents: fn(*mut Node);
    mpv_command_ret: fn(Handle, *mut *const c_char, *mut Node) -> c_int;
    mpv_wait_event: fn(Handle, f64) -> *mut RawEvent;
    mpv_wakeup: fn(Handle);
    mpv_request_log_messages: fn(Handle, *const c_char) -> c_int;
    mpv_render_context_create: fn(*mut Handle, Handle, *mut Param) -> c_int;
    mpv_render_context_set_update_callback: fn(Handle, Option<unsafe extern "C" fn(*mut c_void)>, *mut c_void);
    mpv_render_context_render: fn(Handle, *mut Param) -> c_int;
    mpv_render_context_update: fn(Handle) -> u64;
    mpv_render_context_report_swap: fn(Handle);
    mpv_render_context_free: fn(Handle);
}

#[derive(Debug, Clone, PartialEq)]
pub enum MpvEvent {
    None,
    Shutdown,
    Start { entry: i64 },
    /// `failed`: почему не открылось; без него поток доиграл сам.
    End { entry: i64, stopped: bool, failed: Option<String> },
    /// Адрес оказался списком: дальше играет запись `to`.
    Moved { entry: i64, to: i64 },
    Loaded,
    /// Первый кадр после открытия или перемотки.
    Restart,
    Property { name: String, value: Option<String> },
    Log { level: String, text: String },
}

pub struct Mpv {
    api: Arc<Api>,
    handle: Handle,
}
// libmpv разрешает звать себя из любых потоков.
unsafe impl Send for Mpv {}
unsafe impl Sync for Mpv {}

fn library() -> Result<libloading::Library, String> {
    let names: &[&str] = if cfg!(windows) { &["libmpv-2.dll"] } else { &["libmpv.so.2", "libmpv.so"] };
    let dir = std::env::current_exe().ok().and_then(|p| Some(p.parent()?.to_path_buf()));
    let mut why = String::new();
    for name in names {
        // Сначала своя, рядом с программой, потом системная.
        for path in dir.iter().map(|d| d.join(name)).chain([name.into()]) {
            match unsafe { libloading::Library::new(&path) } {
                Ok(l) => return Ok(l),
                Err(e) => why = e.to_string(),
            }
        }
    }
    Err(why)
}

fn c(s: &str) -> CString {
    CString::new(s.replace('\0', "")).unwrap_or_default()
}
unsafe fn text(p: *const c_char) -> String {
    if p.is_null() { String::new() } else { unsafe { CStr::from_ptr(p) }.to_string_lossy().trim_end().to_owned() }
}

impl Mpv {
    pub fn new(options: &[(&str, &str)]) -> Result<Self, String> {
        let api = Arc::new(unsafe { Api::load(library()?) }.map_err(|e| e.to_string())?);
        #[cfg(unix)]
        unsafe {
            unsafe extern "C" {
                fn setlocale(category: c_int, locale: *const c_char) -> *mut c_char;
            }
            // LC_NUMERIC: с запятой в числах mpv не запускается, а GTK ставит язык системы.
            setlocale(1, c"C".as_ptr());
        }
        let handle = unsafe { (api.mpv_create)() };
        if handle.is_null() {
            return Err("mpv_create".into());
        }
        let mpv = Self { api, handle };
        for (key, value) in options {
            let code = unsafe { (mpv.api.mpv_set_option_string)(mpv.handle, c(key).as_ptr(), c(value).as_ptr()) };
            if code < 0 {
                skmate_types::journal::note("mpv", &format!("{key}={value}: {}", mpv.why(code)));
            }
        }
        let code = unsafe { (mpv.api.mpv_initialize)(mpv.handle) };
        if code < 0 {
            return Err(mpv.why(code));
        }
        unsafe { (mpv.api.mpv_request_log_messages)(mpv.handle, c"warn".as_ptr()) };
        Ok(mpv)
    }

    fn why(&self, code: c_int) -> String {
        unsafe { text((self.api.mpv_error_string)(code)) }
    }

    pub fn set(&self, key: &str, value: &str) -> Result<(), String> {
        let code = unsafe { (self.api.mpv_set_property_string)(self.handle, c(key).as_ptr(), c(value).as_ptr()) };
        if code < 0 { Err(format!("{key}: {}", self.why(code))) } else { Ok(()) }
    }

    pub fn get(&self, key: &str) -> Option<String> {
        unsafe {
            let p = (self.api.mpv_get_property_string)(self.handle, c(key).as_ptr());
            if p.is_null() {
                return None;
            }
            let s = text(p);
            (self.api.mpv_free)(p.cast());
            Some(s)
        }
    }

    pub fn number(&self, key: &str) -> Option<f64> {
        self.get(key)?.parse().ok()
    }

    /// О каждой смене свойства придёт [`MpvEvent::Property`].
    pub fn observe(&self, key: &str) {
        unsafe { (self.api.mpv_observe_property)(self.handle, 0, c(key).as_ptr(), 1) };
    }

    /// Для `loadfile` вернёт номер записи: по нему события старого потока отличаются от нового.
    pub fn command(&self, args: &[&str]) -> Result<Option<i64>, String> {
        let owned: Vec<CString> = args.iter().map(|a| c(a)).collect();
        let mut raw: Vec<*const c_char> = owned.iter().map(|a| a.as_ptr()).chain([std::ptr::null()]).collect();
        let mut node = Node { value: 0, format: 0 };
        let code = unsafe { (self.api.mpv_command_ret)(self.handle, raw.as_mut_ptr(), &mut node) };
        if code < 0 {
            return Err(format!("{}: {}", args.first().unwrap_or(&""), self.why(code)));
        }
        let mut entry = None;
        // 8: словарь, 4: целое
        if node.format == 8 {
            unsafe {
                let list = &*(node.value as usize as *const NodeList);
                for i in 0..list.len.max(0) as usize {
                    let value = &*list.values.add(i);
                    if value.format == 4 && text(*list.keys.add(i)) == "playlist_entry_id" {
                        entry = Some(value.value as i64);
                    }
                }
            }
        }
        unsafe { (self.api.mpv_free_node_contents)(&mut node) };
        Ok(entry)
    }

    pub fn wait(&self, seconds: f64) -> MpvEvent {
        unsafe {
            let e = &*(self.api.mpv_wait_event)(self.handle, seconds);
            match e.id {
                1 => MpvEvent::Shutdown,
                2 => {
                    let l = &*(e.data as *const RawLog);
                    MpvEvent::Log { level: text(l.level), text: format!("{}: {}", text(l.prefix), text(l.text)) }
                }
                6 => MpvEvent::Start { entry: *(e.data as *const i64) },
                7 => {
                    let end = &*(e.data as *const RawEnd);
                    if end.reason == 5 {
                        return MpvEvent::Moved { entry: end.entry, to: end.instead };
                    }
                    // 0 доиграл, 2 остановили, 3 выход, 4 ошибка
                    let failed = (end.reason == 4).then(|| self.why(end.error));
                    MpvEvent::End { entry: end.entry, stopped: matches!(end.reason, 2 | 3), failed }
                }
                8 => MpvEvent::Loaded,
                21 => MpvEvent::Restart,
                22 => {
                    let p = &*(e.data as *const RawProperty);
                    let value = (p.format == 1 && !p.data.is_null()).then(|| text(*(p.data as *const *const c_char)));
                    MpvEvent::Property { name: text(p.name), value }
                }
                _ => MpvEvent::None,
            }
        }
    }

    pub fn wake(&self) {
        unsafe { (self.api.mpv_wakeup)(self.handle) }
    }
}

impl Drop for Mpv {
    fn drop(&mut self) {
        unsafe { (self.api.mpv_terminate_destroy)(self.handle) }
    }
}

type FindGl = Box<dyn Fn(&CStr) -> *mut c_void>;
type Wake = Box<dyn Fn() + Send + Sync>;

/// Рисование в чужой OpenGL (Linux). Создаётся, рисует и удаляется с текущим контекстом OpenGL.
pub struct Render {
    api: Arc<Api>,
    context: Handle,
    _find: Box<FindGl>,
    _wake: Box<Wake>,
}

#[repr(C)]
struct GlInit {
    find: unsafe extern "C" fn(*mut c_void, *const c_char) -> *mut c_void,
    context: *mut c_void,
}
#[repr(C)]
struct Fbo {
    fbo: c_int,
    w: c_int,
    h: c_int,
    format: c_int,
}
unsafe extern "C" fn find_gl(context: *mut c_void, name: *const c_char) -> *mut c_void {
    unsafe { (*(context as *const FindGl))(CStr::from_ptr(name)) }
}
unsafe extern "C" fn woken(context: *mut c_void) {
    unsafe { (*(context as *const Wake))() }
}

impl Render {
    /// `display`: номер вида дисплея у mpv (8 X11, 9 Wayland) и указатель на него; нужен для VA-API.
    pub fn new(mpv: &Mpv, find: FindGl, display: Option<(c_int, *mut c_void)>, wake: Wake) -> Result<Self, String> {
        let find = Box::new(find);
        let wake = Box::new(wake);
        let mut init = GlInit { find: find_gl, context: (&raw const *find).cast_mut().cast() };
        let mut params = vec![Param { kind: 1, data: c"opengl".as_ptr().cast_mut().cast() }, Param { kind: 2, data: (&raw mut init).cast() }];
        params.extend(display.map(|(kind, data)| Param { kind, data }));
        params.push(Param { kind: 0, data: std::ptr::null_mut() });
        let mut context = std::ptr::null_mut();
        let code = unsafe { (mpv.api.mpv_render_context_create)(&mut context, mpv.handle, params.as_mut_ptr()) };
        if code < 0 {
            return Err(mpv.why(code));
        }
        unsafe { (mpv.api.mpv_render_context_set_update_callback)(context, Some(woken), (&raw const *wake).cast_mut().cast()) };
        Ok(Self { api: mpv.api.clone(), context, _find: find, _wake: wake })
    }

    pub fn draw(&self, fbo: c_int, w: c_int, h: c_int) {
        let mut target = Fbo { fbo, w, h, format: 0 };
        let (mut flip, mut wait): (c_int, c_int) = (1, 0);
        let mut params = [
            Param { kind: 3, data: (&raw mut target).cast() },
            Param { kind: 4, data: (&raw mut flip).cast() },
            Param { kind: 12, data: (&raw mut wait).cast() },
            Param { kind: 0, data: std::ptr::null_mut() },
        ];
        unsafe {
            (self.api.mpv_render_context_update)(self.context);
            (self.api.mpv_render_context_render)(self.context, params.as_mut_ptr());
            (self.api.mpv_render_context_report_swap)(self.context);
        }
    }
}

impl Drop for Render {
    fn drop(&mut self) {
        unsafe { (self.api.mpv_render_context_free)(self.context) }
    }
}
