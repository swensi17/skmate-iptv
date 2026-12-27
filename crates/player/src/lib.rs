//! Плеер: libmpv под прозрачной страницей. Страница только говорит, что открыть и где стоит картинка.
pub mod mpv;
mod player;
mod why;
#[cfg(target_os = "linux")]
#[path = "surface_linux.rs"]
pub mod surface;
#[cfg(windows)]
#[path = "surface_windows.rs"]
pub mod surface;

pub use player::Player;

/// Слева, сверху, ширина, высота.
type Dots = (i32, i32, i32, i32);

/// Место картинки в точках окна шириной `width`: левый верхний угол и размер. Округляется наружу: страница закрывает
/// лишнее, а щель между ними была бы видна.
fn pixels(p: skmate_types::player::Place, width: i32) -> Dots {
    let at = |v: f64| v * f64::from(width);
    // Доли от страницы приходят с погрешностью, целое число точек не должно от неё вырасти.
    let (low, high) = (|v: f64| (at(v) + 0.02).floor() as i32, |v: f64| (at(v) - 0.02).ceil() as i32);
    let (x, y) = (low(p.x), low(p.y));
    (x, y, (high(p.x + p.w) - x).max(1), (high(p.y + p.h) - y).max(1))
}

#[cfg(test)]
mod tests {
    use super::pixels;
    use skmate_types::player::Place;

    #[test]
    fn the_picture_covers_its_hole() {
        let whole = Place { w: 1.0, h: 0.5625, ..Default::default() };
        assert_eq!(pixels(whole, 1280), (0, 0, 1280, 720));
        assert_eq!(pixels(whole, 1601), (0, 0, 1601, 901));
        let near = Place { x: 518.0 / 1028.0, y: 52.0 / 1028.0, w: 494.0 / 1028.0, h: 278.0 / 1028.0, fill: false };
        assert_eq!(pixels(near, 1028), (518, 52, 494, 278));
        assert_eq!(pixels(near, 1285), (647, 65, 618, 348));
        assert_eq!(pixels(Place::default(), 1280), (0, 0, 1, 1));
    }

    #[test]
    fn a_grown_picture_goes_past_the_edges() {
        let grown = Place { x: -0.1, y: -0.05625, w: 1.2, h: 0.675, fill: false };
        assert_eq!(pixels(grown, 1000), (-100, -57, 1200, 676));
    }
}
