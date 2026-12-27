#![cfg_attr(windows, windows_subsystem = "windows")]
//! Проба: родной интерфейс на Slint, картинка libmpv рисуется в том же OpenGL под списком.
use mpvlib::{Mpv, Render};
use slint::{ComponentHandle, ModelRc, VecModel};
use std::{cell::RefCell, rc::Rc, sync::Arc, time::{Duration, Instant, SystemTime, UNIX_EPOCH}};
slint::include_modules!();

fn mark(name: &str, data: &str) {
    let now = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_millis() as u64;
    let t0 = std::env::var("PROBA_T0").ok().and_then(|v| v.parse().ok()).unwrap_or(now);
    if let Ok(p) = std::env::var("PROBA_LOG") { use std::io::Write; if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(p) { let _ = f.write_all(format!("{}\t{name}\t{data}\n", now - t0).as_bytes()); } }
}
fn stat(d: &mut [f64]) -> String {
    if d.is_empty() { return "нет кадров".into(); }
    d.sort_by(f64::total_cmp); let q = |p: f64| d[((d.len() - 1) as f64 * p) as usize];
    format!("n={} p50={:.1} p95={:.1} p99={:.1} max={:.1} >25мс={}", d.len(), q(0.5), q(0.95), q(0.99), q(1.0), d.iter().filter(|x| **x > 25.0).count())
}
#[derive(Default)]
struct Frames { last: Option<Instant>, list: Vec<f64>, seen: bool }

fn main() {
    mark("main", "");
    let _ = slint::BackendSelector::new().backend_name("winit".into()).renderer_name("femtovg".into()).select();
    let ui = Main::new().unwrap();
    if std::env::var("PROBA_FULL").is_ok() { ui.window().set_fullscreen(true); }
    let mpv = Arc::new(Mpv::new(&[("vo", "libmpv"), ("hwdec", "auto-safe"), ("osc", "no"), ("keep-open", "yes"), ("cache", "yes"), ("demuxer-max-bytes", "32MiB"), ("demuxer-max-back-bytes", "8MiB"), ("background-color", "#000000"),
        ("gpu-dumb-mode", if std::env::var("PROBA_SOFT").is_ok() { "yes" } else { "auto" })]).map_err(|e| mark("mpv", &e)).unwrap());
    let m = mpv.clone();
    std::thread::spawn(move || { let mut n = 0; loop {
        let (id, text) = m.wait(1.0);
        if id == mpvlib::EV_RESTART { mark("picture", &m.facts()); }
        if let Some(t) = text { mark("mpv", &t); }
        n += 1; if n % 5 == 0 { mark("facts", &m.facts()); }
    } });
    let frames: Rc<RefCell<Frames>> = Default::default();
    let (f, weak, mp) = (frames.clone(), ui.as_weak(), mpv.clone());
    let mut render: Option<Render> = None; let mut placed: Option<[f32; 4]> = None;
    ui.window().set_rendering_notifier(move |state, api| match state {
        slint::RenderingState::RenderingSetup => if let slint::GraphicsAPI::NativeOpenGL { get_proc_address } = api {
            // указатель живёт только здесь, поэтому рендер mpv создаётся тут же и целиком
            let get: &dyn Fn(&std::ffi::CStr) -> *const std::ffi::c_void = get_proc_address;
            let get: &'static dyn Fn(&std::ffi::CStr) -> *const std::ffi::c_void = unsafe { std::mem::transmute(get) };
            let w = weak.clone();
            let display = display(&weak.unwrap());
            let r = Render::new(&mp, Box::new(move |n| get(n)), display, Box::new(move || { let _ = w.upgrade_in_event_loop(|u| u.window().request_redraw()); }));
            mark("window", &format!("{:?}", r.as_ref().err())); render = r.ok();
        },
        slint::RenderingState::BeforeRendering => if let (Some(r), Some(u)) = (&render, weak.upgrade()) {
            r.update();
            let place = if u.get_full() { [0.0; 4] } else { [u.get_hx(), u.get_hy(), (1.0 - u.get_hx() - u.get_hw()).max(0.0), (1.0 - u.get_hy() - u.get_hh()).max(0.0)] };
            if placed != Some(place) { placed = Some(place); for (k, v) in ["left", "top", "right", "bottom"].iter().zip(place) { mp.set(&format!("video-margin-ratio-{k}"), &v.to_string()); } }
            let s = u.window().size(); r.draw(0, s.width as i32, s.height as i32, true);
        },
        slint::RenderingState::AfterRendering => {
            if let Some(r) = &render { r.swapped(); }
            let mut f = f.borrow_mut(); let now = Instant::now();
            if let Some(l) = f.last { let d = (now - l).as_secs_f64() * 1000.0; f.list.push(d); }
            f.last = Some(now);
            if !f.seen && weak.unwrap().get_rows().row_count() > 0 { f.seen = true; mark("list", ""); }
        },
        slint::RenderingState::RenderingTeardown => render = None,
        _ => {}
    }).unwrap();
    use slint::Model;
    let w = ui.as_weak();
    std::thread::spawn(move || {
        let text = ureq::get(&std::env::var("PROBA_PL").unwrap_or_default()).call().ok().and_then(|mut r| r.body_mut().with_config().limit(200 << 20).read_to_string().ok()).unwrap_or_default();
        let rows: Vec<Row> = text.lines().filter_map(|l| l.strip_prefix("#EXTINF:")).filter_map(|l| l.rsplit_once("\",")).enumerate()
            .map(|(i, (_, n))| Row { number: format!("{}", i + 1).into(), name: n.into(), now: format!("Передача {}", i + 1).into(), part: 0.4 }).collect();
        mark("parsed", &rows.len().to_string());
        let _ = w.upgrade_in_event_loop(move |u| { u.set_rows(ModelRc::new(VecModel::from(rows))); u.set_groups(ModelRc::new(VecModel::from((0..12).map(|i| format!("Группа {i}").into()).collect::<Vec<slint::SharedString>>()))); });
    });
    // сценарий замера, как у пробы Tauri
    let (w, mp2) = (ui.as_weak(), mpv.clone());
    let step = move |u: &Main| { let a = u.get_at() + 1; u.set_at(a); let top = (a as f32 * 70.0 - 280.0).max(0.0); u.set_top(top); u.window().request_redraw(); };
    let timer = slint::Timer::default(); let start = Rc::new(RefCell::new(None::<Instant>)); let mut stage = 0; let mut last = Instant::now();
    timer.start(slint::TimerMode::Repeated, Duration::from_millis(4), move || {
        let Some(u) = w.upgrade() else { return };
        if start.borrow().is_none() { if frames.borrow().seen { *start.borrow_mut() = Some(Instant::now()); } return; }
        let t = start.borrow().unwrap().elapsed().as_secs_f64();
        let clear = || { let mut f = frames.borrow_mut(); f.list.clear(); f.last = None; };
        let every = |ms: u64, last: &mut Instant| if last.elapsed() >= Duration::from_millis(ms) { *last = Instant::now(); step(&u); };
        if matches!(stage, 2 | 3 | 9) { u.window().request_redraw(); }
        match stage {
            0 if t > 8.0 => { mark("idle", ""); stage = 1; }
            1 if t > 11.0 => { clear(); stage = 2; }
            2 => { every(33, &mut last); if t > 16.0 { mark("scroll33", &stat(&mut frames.borrow_mut().list)); clear(); stage = 3; } }
            3 => { every(12, &mut last); if t > 21.0 { mark("scroll0", &stat(&mut frames.borrow_mut().list)); stage = 4; } }
            4 => { mark("open", ""); mp2.command(&["loadfile", &std::env::var("PROBA_LIVE").unwrap_or_default()]); u.set_full(true); stage = 5; }
            5 if t > 34.0 => { mark("full", ""); stage = 6; }
            6 if t > 38.0 => { u.set_full(false); stage = 7; }
            7 if t > 43.0 => { mark("mini", ""); stage = 8; }
            8 if t > 47.0 => { clear(); stage = 9; }
            9 => { every(33, &mut last); if t > 52.0 { mark("scrollvideo", &stat(&mut frames.borrow_mut().list)); mark("done", ""); stage = 10; } }
            _ => {}
        }
    });
    ui.run().unwrap();
}

#[cfg(target_os = "linux")]
fn display(u: &Main) -> Option<(i32, *mut std::ffi::c_void)> {
    use raw_window_handle::{HasDisplayHandle, RawDisplayHandle};
    let h = u.window().window_handle();
    match h.display_handle().ok()?.as_raw() {
        RawDisplayHandle::Wayland(w) => Some((9, w.display.as_ptr())),
        RawDisplayHandle::Xlib(x) => x.display.map(|d| (8, d.as_ptr())),
        _ => None,
    }
}
#[cfg(not(target_os = "linux"))]
fn display(_: &Main) -> Option<(i32, *mut std::ffi::c_void)> { None }
