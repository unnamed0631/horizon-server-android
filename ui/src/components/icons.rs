use gpui::{
    canvas, point, prelude::*, px, AnyElement, Hsla, IntoElement, PathBuilder, Pixels, Point,
    Window,
};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Icon {
    Servers,
    Overview,
    Console,
    Metrics,
    Backups,
    Settings,
    Plus,
    ChevronLeft,
    ChevronDown,
    Home,
    Files,
    Profile,
    Window,
    Play,
    Stop,
    Kebab,
    Folder,
    File,
    Search,
    Globe,
    Discord,
}

impl Icon {
    pub fn label(self) -> &'static str {
        match self {
            Icon::Servers => "Servers",
            Icon::Overview => "Overview",
            Icon::Console => "Console",
            Icon::Metrics => "Metrics",
            Icon::Backups => "Backups",
            Icon::Settings => "Settings",
            Icon::Plus => "Add",
            Icon::ChevronLeft => "Back",
            Icon::ChevronDown => "More",
            Icon::Home => "Home",
            Icon::Files => "Files",
            Icon::Profile => "Profile",
            Icon::Window => "Window",
            Icon::Play => "Start",
            Icon::Stop => "Stop",
            Icon::Kebab => "More",
            Icon::Folder => "Folder",
            Icon::File => "File",
            Icon::Search => "Search",
            Icon::Globe => "Network",
            Icon::Discord => "Discord",
        }
    }

    pub fn default_size(self) -> f32 {
        match self {
            Icon::ChevronLeft | Icon::ChevronDown => 34.0,
            Icon::Plus => 22.0,
            Icon::Kebab => 20.0,
            Icon::Play | Icon::Stop => 18.0,
            _ => 22.0,
        }
    }
}

pub fn icon(kind: Icon, color: Hsla, size: f32) -> AnyElement {
    let painter = Painter { kind, color };
    canvas(move |_, _, _| (), move |bounds, _, window, _| painter.paint(bounds, window))
        .w(px(size))
        .h(px(size))
        .flex_none()
        .into_any_element()
}

struct Painter {
    kind: Icon,
    color: Hsla,
}

impl Painter {
    fn paint(self, bounds: gpui::Bounds<Pixels>, window: &mut Window) {
        let width = bounds.size.width.as_f32();
        if width <= 0.0 {
            return;
        }
        let scale = width / 24.0;
        let ox = bounds.origin.x.as_f32();
        let oy = bounds.origin.y.as_f32();
        let pt = move |x: f32, y: f32| point(px(ox + x * scale), px(oy + y * scale));
        let line = px(1.8 * scale);
        let line_thick = px(2.0 * scale);
        match self.kind {
            Icon::Home => {
                let mut path = PathBuilder::stroke(line);
                path.move_to(pt(3.2, 10.4));
                path.line_to(pt(12.0, 3.4));
                path.line_to(pt(20.8, 10.4));
                path.move_to(pt(5.4, 9.2));
                path.line_to(pt(5.4, 20.6));
                path.line_to(pt(18.6, 20.6));
                path.line_to(pt(18.6, 9.2));
                path.move_to(pt(9.6, 20.6));
                path.line_to(pt(9.6, 14.4));
                path.line_to(pt(14.4, 14.4));
                path.line_to(pt(14.4, 20.6));
                self.stroke(window, path);
            }
            Icon::Files | Icon::Folder => {
                let mut path = PathBuilder::stroke(line);
                path.move_to(pt(3.0, 7.0));
                path.line_to(pt(3.0, 5.6));
                path.line_to(pt(9.6, 5.6));
                path.line_to(pt(11.8, 8.0));
                path.line_to(pt(21.0, 8.0));
                path.line_to(pt(21.0, 18.8));
                path.line_to(pt(3.0, 18.8));
                path.close();
                self.stroke(window, path);
            }
            Icon::Profile => {
                let mut path = PathBuilder::stroke(line);
                circle(&mut path, &pt, 12.0, 7.6, 3.4);
                path.move_to(pt(4.6, 20.4));
                path.cubic_bezier_to(pt(12.0, 13.8), pt(5.6, 18.2), pt(8.4, 13.8));
                path.cubic_bezier_to(pt(19.4, 20.4), pt(15.6, 13.8), pt(18.4, 18.2));
                self.stroke(window, path);
            }
            Icon::Window => {
                let mut path = PathBuilder::stroke(line);
                rounded_rect(&mut path, &pt, 3.4, 4.6, 17.2, 14.8, 2.6);
                path.move_to(pt(3.4, 9.2));
                path.line_to(pt(20.6, 9.2));
                self.stroke(window, path);
                let mut dots = PathBuilder::fill();
                circle(&mut dots, &pt, 6.4, 6.9, 0.8);
                circle(&mut dots, &pt, 9.2, 6.9, 0.8);
                self.fill(window, dots);
            }
            Icon::Servers => {
                let mut rack = |top: f32| {
                    let mut path = PathBuilder::stroke(px(1.5 * scale));
                    rounded_rect(&mut path, &pt, 4.0, top, 16.0, 5.4, 1.4);
                    path.move_to(pt(7.0, top + 2.7));
                    path.line_to(pt(7.2, top + 2.7));
                    self.stroke(window, path);
                };
                rack(5.2);
                rack(12.4);
            }
            Icon::Overview => {
                let mut cell = |x: f32, y: f32, filled: bool| {
                    if filled {
                        let mut path = PathBuilder::fill();
                        rounded_rect(&mut path, &pt, x, y, 7.4, 7.4, 1.6);
                        self.fill(window, path);
                    } else {
                        let mut path = PathBuilder::stroke(px(1.5 * scale));
                        rounded_rect(&mut path, &pt, x, y, 7.4, 7.4, 1.6);
                        self.stroke(window, path);
                    }
                };
                cell(4.0, 4.0, true);
                cell(12.6, 4.0, false);
                cell(4.0, 12.6, false);
                cell(12.6, 12.6, true);
            }
            Icon::Console => {
                let mut path = PathBuilder::stroke(line_thick);
                path.move_to(pt(4.0, 6.0));
                path.line_to(pt(9.8, 12.0));
                path.line_to(pt(4.0, 18.0));
                path.move_to(pt(12.4, 18.0));
                path.line_to(pt(20.0, 18.0));
                self.stroke(window, path);
            }
            Icon::Metrics => {
                let width = 4.2;
                let mut bar = |x: f32, top: f32| {
                    let mut path = PathBuilder::fill();
                    rounded_rect(&mut path, &pt, x, top, width, 20.4 - top, 1.4);
                    self.fill(window, path);
                };
                bar(4.0, 12.0);
                bar(9.9, 7.2);
                bar(15.8, 3.8);
            }
            Icon::Backups => {
                let mut path = PathBuilder::stroke(line);
                rounded_rect(&mut path, &pt, 3.2, 4.6, 17.6, 5.4, 1.6);
                path.move_to(pt(4.8, 10.0));
                path.line_to(pt(4.8, 19.0));
                path.line_to(pt(19.2, 19.0));
                path.line_to(pt(19.2, 10.0));
                path.move_to(pt(9.4, 13.0));
                path.line_to(pt(14.6, 13.0));
                self.stroke(window, path);
            }
            Icon::Settings => {
                let mut path = PathBuilder::stroke(px(1.6 * scale));
                circle(&mut path, &pt, 12.0, 12.0, 3.3);
                circle(&mut path, &pt, 12.0, 12.0, 7.2);
                for step in 0..8 {
                    let angle = std::f32::consts::TAU * step as f32 / 8.0;
                    let (sin, cos) = angle.sin_cos();
                    path.move_to(pt(12.0 + cos * 7.2, 12.0 + sin * 7.2));
                    path.line_to(pt(12.0 + cos * 9.6, 12.0 + sin * 9.6));
                }
                self.stroke(window, path);
            }
            Icon::Plus => {
                let mut path = PathBuilder::stroke(px(2.2 * scale));
                path.move_to(pt(12.0, 5.0));
                path.line_to(pt(12.0, 19.0));
                path.move_to(pt(5.0, 12.0));
                path.line_to(pt(19.0, 12.0));
                self.stroke(window, path);
            }
            Icon::ChevronLeft => {
                let mut path = PathBuilder::stroke(px(2.0 * scale));
                path.move_to(pt(15.0, 4.5));
                path.line_to(pt(7.5, 12.0));
                path.line_to(pt(15.0, 19.5));
                self.stroke(window, path);
            }
            Icon::ChevronDown => {
                let mut path = PathBuilder::stroke(px(2.0 * scale));
                path.move_to(pt(6.0, 9.5));
                path.line_to(pt(12.0, 15.5));
                path.line_to(pt(18.0, 9.5));
                self.stroke(window, path);
            }
            Icon::Play => {
                let mut path = PathBuilder::fill();
                path.move_to(pt(8.0, 4.6));
                path.line_to(pt(19.0, 12.0));
                path.line_to(pt(8.0, 19.4));
                path.close();
                self.fill(window, path);
            }
            Icon::Stop => {
                let mut path = PathBuilder::fill();
                rounded_rect(&mut path, &pt, 6.0, 6.0, 12.0, 12.0, 2.4);
                self.fill(window, path);
            }
            Icon::Kebab => {
                let mut path = PathBuilder::fill();
                circle(&mut path, &pt, 12.0, 5.4, 1.6);
                circle(&mut path, &pt, 12.0, 12.0, 1.6);
                circle(&mut path, &pt, 12.0, 18.6, 1.6);
                self.fill(window, path);
            }
            Icon::File => {
                let mut path = PathBuilder::stroke(px(1.6 * scale));
                path.move_to(pt(5.0, 3.4));
                path.line_to(pt(14.0, 3.4));
                path.line_to(pt(19.0, 8.4));
                path.line_to(pt(19.0, 20.6));
                path.line_to(pt(5.0, 20.6));
                path.close();
                path.move_to(pt(13.6, 3.8));
                path.line_to(pt(13.6, 8.8));
                path.line_to(pt(18.6, 8.8));
                path.move_to(pt(8.0, 13.0));
                path.line_to(pt(16.0, 13.0));
                path.move_to(pt(8.0, 16.6));
                path.line_to(pt(13.6, 16.6));
                self.stroke(window, path);
            }
            Icon::Search => {
                let mut path = PathBuilder::stroke(px(1.9 * scale));
                circle(&mut path, &pt, 10.4, 10.4, 5.8);
                path.move_to(pt(14.8, 14.8));
                path.line_to(pt(20.4, 20.4));
                self.stroke(window, path);
            }
            Icon::Globe => {
                let mut path = PathBuilder::stroke(px(1.5 * scale));
                circle(&mut path, &pt, 12.0, 12.0, 8.2);
                path.move_to(pt(3.8, 12.0));
                path.line_to(pt(20.2, 12.0));
                let mut ellipse = PathBuilder::stroke(px(1.5 * scale));
                ellipse.move_to(pt(12.0, 3.8));
                ellipse.cubic_bezier_to(pt(8.0, 12.0), pt(9.6, 5.8), pt(8.0, 9.0));
                ellipse.cubic_bezier_to(pt(12.0, 20.2), pt(8.0, 15.0), pt(9.6, 18.2));
                ellipse.cubic_bezier_to(pt(16.0, 12.0), pt(14.4, 18.2), pt(16.0, 15.0));
                ellipse.cubic_bezier_to(pt(12.0, 3.8), pt(16.0, 9.0), pt(14.4, 5.8));
                self.stroke(window, path);
                self.stroke(window, ellipse);
            }
            Icon::Discord => {
                let mut body = PathBuilder::stroke(px(1.7 * scale));
                rounded_rect(&mut body, &pt, 4.0, 6.4, 16.0, 11.2, 5.0);
                self.stroke(window, body);
                let mut eyes = PathBuilder::fill();
                circle(&mut eyes, &pt, 9.0, 11.6, 1.35);
                circle(&mut eyes, &pt, 15.0, 11.6, 1.35);
                self.fill(window, eyes);
            }
        }
    }

    fn stroke(&self, window: &mut Window, path: PathBuilder) {
        if let Ok(path) = path.build() {
            window.paint_path(path, self.color);
        }
    }

    fn fill(&self, window: &mut Window, path: PathBuilder) {
        if let Ok(path) = path.build() {
            window.paint_path(path, self.color);
        }
    }
}

fn circle(
    path: &mut PathBuilder,
    pt: &impl Fn(f32, f32) -> Point<Pixels>,
    cx: f32,
    cy: f32,
    r: f32,
) {
    let k = 0.552_284_8 * r;
    path.move_to(pt(cx + r, cy));
    path.cubic_bezier_to(pt(cx, cy + r), pt(cx + r, cy + k), pt(cx + k, cy + r));
    path.cubic_bezier_to(pt(cx - r, cy), pt(cx - k, cy + r), pt(cx - r, cy + k));
    path.cubic_bezier_to(pt(cx, cy - r), pt(cx - r, cy - k), pt(cx - k, cy - r));
    path.cubic_bezier_to(pt(cx + r, cy), pt(cx + k, cy - r), pt(cx + r, cy - k));
    path.close();
}

fn rounded_rect(
    path: &mut PathBuilder,
    pt: &impl Fn(f32, f32) -> Point<Pixels>,
    x: f32,
    y: f32,
    w: f32,
    h: f32,
    r: f32,
) {
    path.move_to(pt(x + r, y));
    path.line_to(pt(x + w - r, y));
    path.curve_to(pt(x + w, y + r), pt(x + w, y));
    path.line_to(pt(x + w, y + h - r));
    path.curve_to(pt(x + w - r, y + h), pt(x + w, y + h));
    path.line_to(pt(x + r, y + h));
    path.curve_to(pt(x, y + h - r), pt(x, y + h));
    path.line_to(pt(x, y + r));
    path.curve_to(pt(x + r, y), pt(x, y));
    path.close();
}
