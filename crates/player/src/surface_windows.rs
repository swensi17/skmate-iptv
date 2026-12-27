//! Окно mpv внутри окна WebView2, ниже страницы: она прозрачна там, где стоит картинка. Рисует и выводит кадры сам mpv
//! через D3D11, поэтому декодирует видеокарта и копий через память нет.
use skmate_types::player::Place;
use windows::Win32::{
    Foundation::{HWND, LPARAM, LRESULT, RECT, WPARAM},
    Graphics::Gdi::{BLACK_BRUSH, GetStockObject, HBRUSH},
    System::LibraryLoader::GetModuleHandleW,
    UI::WindowsAndMessaging::*,
};
use windows::core::w;

/// Работает только в главном потоке окна, кроме [`Surface::place`].
#[derive(Debug, Clone, Copy)]
pub struct Surface {
    host: isize,
    video: isize,
}

unsafe extern "system" fn proc(h: HWND, m: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    unsafe { DefWindowProcW(h, m, w, l) }
}
fn window(h: isize) -> HWND {
    HWND(h as *mut _)
}

impl Surface {
    /// `top`: окно программы. Звать в главном потоке, когда страница уже создана.
    pub fn new(top: isize) -> Result<Self, String> {
        unsafe {
            let host = FindWindowExW(Some(window(top)), None, w!("WRY_WEBVIEW"), None).unwrap_or(window(top));
            let instance = GetModuleHandleW(None).map_err(|e| e.message())?;
            let class = WNDCLASSEXW {
                cbSize: size_of::<WNDCLASSEXW>() as u32,
                lpfnWndProc: Some(proc),
                hInstance: instance.into(),
                hbrBackground: HBRUSH(GetStockObject(BLACK_BRUSH).0),
                lpszClassName: w!("SkMateVideo"),
                ..Default::default()
            };
            RegisterClassExW(&class);
            // Выключено: мышь и клавиши достаются странице.
            let style = WS_CHILD | WS_VISIBLE | WS_DISABLED | WS_CLIPCHILDREN;
            let video = CreateWindowExW(WS_EX_NOPARENTNOTIFY, w!("SkMateVideo"), None, style, 0, 0, 16, 9, Some(host), None, Some(instance.into()), None)
                .map_err(|e| e.message())?;
            SetWindowPos(video, Some(HWND_BOTTOM), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE).map_err(|e| e.message())?;
            Ok(Self { host: host.0 as isize, video: video.0 as isize })
        }
    }

    pub fn options(&self) -> Vec<(&'static str, String)> {
        vec![("wid", self.video.to_string()), ("vo", "gpu-next,gpu".into()), ("gpu-context", "d3d11".into()), ("input-cursor", "no".into())]
    }

    pub fn place(&self, p: Place) {
        unsafe {
            let mut r = RECT::default();
            let _ = GetClientRect(window(self.host), &mut r);
            let px = |v: f64| (v * f64::from(r.right)).round() as i32;
            let _ = SetWindowPos(window(self.video), Some(HWND_BOTTOM), px(p.x), px(p.y), px(p.w).max(1), px(p.h).max(1), SWP_NOACTIVATE | SWP_ASYNCWINDOWPOS);
        }
    }
}
