//! Окно mpv внутри окна WebView2, ниже страницы: она прозрачна там, где стоит картинка. Рисует и выводит кадры сам mpv
//! через D3D11, поэтому декодирует видеокарта и копий через память нет.
use crate::pixels;
use skmate_types::player::Place;
use std::sync::Mutex;
use windows::Win32::{
    Foundation::{HWND, LPARAM, LRESULT, RECT, WPARAM},
    Graphics::Gdi::{BLACK_BRUSH, GetStockObject, HBRUSH},
    System::LibraryLoader::GetModuleHandleW,
    UI::WindowsAndMessaging::*,
};
use windows::core::w;

/// Создаётся в главном потоке окна, остальное можно звать из любого.
#[derive(Debug)]
pub struct Surface {
    top: isize,
    video: isize,
    /// Место и точки, в которых картинка уже стоит.
    last: Mutex<(Option<Place>, (i32, i32, i32, i32))>,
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
            Ok(Self { top, video: video.0 as isize, last: Mutex::default() })
        }
    }

    pub fn options(&self) -> Vec<(&'static str, String)> {
        vec![("wid", self.video.to_string()), ("vo", "gpu-next,gpu".into()), ("gpu-context", "d3d11".into()), ("input-cursor", "no".into())]
    }

    pub fn place(&self, p: Place) {
        self.last.lock().unwrap_or_else(|e| e.into_inner()).0 = Some(p);
        self.follow();
    }

    /// Окно изменило размер: место задано долями, точки другие.
    pub fn follow(&self) {
        let mut last = self.last.lock().unwrap_or_else(|e| e.into_inner());
        let mut r = RECT::default();
        // Страница занимает всё окно; её собственное окно узнаёт о новом размере позже этого.
        // Свёрнутое окно размера не имеет.
        if unsafe { GetClientRect(window(self.top), &mut r) }.is_err() || r.right < 1 {
            return;
        }
        let Some(at) = last.0.map(|p| pixels(p, r.right)) else { return };
        if at == last.1 {
            return;
        }
        last.1 = at;
        let (x, y, w, h) = at;
        let _ = unsafe { SetWindowPos(window(self.video), None, x, y, w, h, SWP_NOACTIVATE | SWP_NOZORDER | SWP_ASYNCWINDOWPOS) };
    }
}
