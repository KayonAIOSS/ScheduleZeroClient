//! App themes: a base (Midnight, Dark gray, Light gray, White, Navy, Paper) × an accent colour × a
//! style (Material You, iOS, Liquid Glass, Windows, Expressive, Classic, Outlined). Colours are worked out from the base and accent with
//! the same recipe as Android's `ui/theme/Themes.kt`; keep the two the same. The choice is saved as
//! "base:accent:style" in the account's preferences, so it follows the person.

pub struct Base {
    pub id: &'static str,
    pub name: &'static str,
    pub dark: bool,
    /// bg, on_bg, sc_low, sc, sc_high, sc_highest, on_surface_v, outline, outline_v, error
    surfaces: [&'static str; 10],
    /// How much of the accent tints the surfaces.
    tint: f64,
}

pub const BASES: [Base; 6] = [
    Base { id: "midnight", name: "Midnight", dark: true, tint: 0.05,
           surfaces: ["#000000", "#FFFFFF", "#08080A", "#0E0E12", "#16161C", "#1E1E26", "#B9B3C6", "#4A4A57", "#26262F", "#FF6E7F"] },
    Base { id: "darkgray", name: "Dark gray", dark: true, tint: 0.03,
           surfaces: ["#1C1C1E", "#FFFFFF", "#202022", "#2C2C2E", "#3A3A3C", "#48484A", "#AEAEB2", "#636366", "#3A3A3C", "#FF6E7F"] },
    Base { id: "lightgray", name: "Light gray", dark: false, tint: 0.02,
           surfaces: ["#F2F2F7", "#0B0B0F", "#E9E9EE", "#FFFFFF", "#E5E5EA", "#D8D8DE", "#6C6C70", "#AEAEB2", "#D1D1D6", "#C62839"] },
    Base { id: "white", name: "White", dark: false, tint: 0.0,
           surfaces: ["#FFFFFF", "#111111", "#F7F7F9", "#FFFFFF", "#F0F0F3", "#E6E6EA", "#5F6368", "#BDBDC2", "#E3E3E8", "#C62839"] },
    Base { id: "navy", name: "Navy", dark: true, tint: 0.04,
           surfaces: ["#0A1020", "#FFFFFF", "#0E1628", "#131C31", "#1A2440", "#222D4D", "#A9B4CC", "#4A5675", "#25304D", "#FF6E7F"] },
    Base { id: "paper", name: "Paper", dark: false, tint: 0.03,
           surfaces: ["#F5EFE3", "#1E1A14", "#EDE6D8", "#FBF7EF", "#E8E0D0", "#DDD3C0", "#6B6255", "#B3A893", "#DCD2BF", "#B3261E"] },
];

pub struct Accent {
    pub id: &'static str,
    pub name: &'static str,
    /// Tone used on dark bases, and on light bases.
    pub on_dark: &'static str,
    pub on_light: &'static str,
}

pub const ACCENTS: [Accent; 9] = [
    Accent { id: "purple", name: "Purple", on_dark: "#B388FF", on_light: "#6E4FC4" },
    Accent { id: "blue", name: "Blue", on_dark: "#82B1FF", on_light: "#1565C0" },
    Accent { id: "cyan", name: "Cyan", on_dark: "#4DD0E1", on_light: "#00838F" },
    Accent { id: "green", name: "Green", on_dark: "#7BD88F", on_light: "#1B8A4B" },
    Accent { id: "yellow", name: "Yellow", on_dark: "#FFD54F", on_light: "#9A7A00" },
    Accent { id: "orange", name: "Orange", on_dark: "#FFAB66", on_light: "#C2410C" },
    Accent { id: "red", name: "Red", on_dark: "#FF6B6B", on_light: "#C62828" },
    Accent { id: "pink", name: "Pink", on_dark: "#FF80AB", on_light: "#C2185B" },
    Accent { id: "mono", name: "Mono", on_dark: "#E0E0E0", on_light: "#3A3A3C" },
];

pub struct Style {
    pub id: &'static str,
    pub name: &'static str,
    pub blurb: &'static str,
}

pub const STYLES: [Style; 7] = [
    Style { id: "material", name: "Material You", blurb: "Rounded cards and pill buttons, like Android." },
    Style { id: "ios", name: "iOS", blurb: "Grouped lists and rounded rectangles, like iPhone settings." },
    Style { id: "glass", name: "Liquid Glass", blurb: "See-through frosted panels over a soft glow." },
    Style { id: "fluent", name: "Windows", blurb: "Square-ish corners and crisp lines, like Windows 11." },
    Style { id: "expressive", name: "Expressive", blurb: "Material 3 Expressive: big soft shapes, tinted panels, bold type." },
    Style { id: "classic", name: "Classic", blurb: "Material 2, older Android: small corners and raised cards with shadows." },
    Style { id: "outline", name: "Outlined", blurb: "No fills, just clean lines around everything." },
];

pub struct Theme {
    pub base: &'static Base,
    pub accent: &'static Accent,
    pub style: &'static Style,
    /// In stylesheet order: see `CSS_VARS`.
    pub colors: [String; 17],
}

impl Theme {
    pub fn dark(&self) -> bool {
        self.base.dark
    }
    pub fn spec(&self) -> String {
        format!("{}:{}:{}", self.base.id, self.accent.id, self.style.id)
    }
    pub fn bg(&self) -> &str {
        &self.colors[7]
    }
}

pub const CSS_VARS: [&str; 17] = ["--primary", "--on-primary", "--primary-c", "--on-primary-c", "--secondary", "--secondary-c",
    "--on-secondary-c", "--bg", "--on-bg", "--sc-low", "--sc", "--sc-high", "--sc-highest", "--on-surface-v", "--outline",
    "--outline-v", "--error"];

fn rgb(hex: &str) -> (f64, f64, f64) {
    let h = hex.trim_start_matches('#');
    let p = |i: usize| u8::from_str_radix(h.get(i..i + 2).unwrap_or("00"), 16).unwrap_or(0) as f64;
    (p(0), p(2), p(4))
}

fn hex((r, g, b): (f64, f64, f64)) -> String {
    let c = |v: f64| v.round().clamp(0.0, 255.0) as u8;
    format!("#{:02X}{:02X}{:02X}", c(r), c(g), c(b))
}

/// `a` moved `t` of the way towards `b`.
pub fn mix(a: &str, b: &str, t: f64) -> String {
    let (x, y) = (rgb(a), rgb(b));
    hex((x.0 + (y.0 - x.0) * t, x.1 + (y.1 - x.1) * t, x.2 + (y.2 - x.2) * t))
}

/// Relative luminance (0 black .. 1 white).
pub fn luminance(c: &str) -> f64 {
    let (r, g, b) = rgb(c);
    let f = |v: f64| {
        let v = v / 255.0;
        if v <= 0.03928 { v / 12.92 } else { ((v + 0.055) / 1.055).powf(2.4) }
    };
    0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b)
}

/// Black or white, whichever reads better on `c`.
pub fn ink(c: &str) -> &'static str {
    if luminance(c) > 0.4 { "#000000" } else { "#FFFFFF" }
}

pub fn build(base: &'static Base, accent: &'static Accent, style: &'static Style) -> Theme {
    let s = base.surfaces;
    let primary = if base.dark { accent.on_dark } else { accent.on_light };
    let tint = |c: &str| mix(c, primary, base.tint);
    let on_primary_c = if base.dark { mix(primary, "#FFFFFF", 0.6) } else { mix(primary, "#000000", 0.55) };
    Theme {
        base,
        accent,
        style,
        colors: [
            primary.to_string(),
            ink(primary).to_string(),
            mix(s[0], primary, if base.dark { 0.28 } else { 0.18 }),
            on_primary_c.clone(),
            mix(primary, s[1], 0.25),
            mix(s[4], primary, if base.dark { 0.14 } else { 0.10 }),
            on_primary_c,
            s[0].to_string(),
            s[1].to_string(),
            tint(s[2]),
            tint(s[3]),
            tint(s[4]),
            tint(s[5]),
            s[6].to_string(),
            s[7].to_string(),
            tint(s[8]),
            s[9].to_string(),
        ],
    }
}

/// "base:accent:style" (any part may be missing or unknown) -> a theme. Older single ids and the
/// old dark-mode switch map onto the nearest new theme.
pub fn parse(spec: &str, dark_fallback: bool) -> Theme {
    let mut it = spec.split(':');
    let (b, a, st) = (it.next().unwrap_or(""), it.next().unwrap_or(""), it.next().unwrap_or(""));
    let (b, a) = match b {
        // themes before bases and accents existed
        "daylight" => ("white", "cyan"),
        "forest" => ("midnight", "green"),
        "ocean" => ("midnight", "blue"),
        "sunset" => ("midnight", "orange"),
        "amber" => ("midnight", "yellow"),
        "crimson" => ("midnight", "red"),
        "mono" => ("midnight", "mono"),
        "lavender" => ("white", "purple"),
        "rose" => ("white", "pink"),
        "mint" => ("white", "green"),
        "slate" => ("lightgray", "blue"),
        other => (other, a),
    };
    let base = BASES.iter().find(|x| x.id == b).unwrap_or(if b.is_empty() && !dark_fallback { &BASES[3] } else { &BASES[0] });
    let accent = ACCENTS.iter().find(|x| x.id == a).unwrap_or(if b.is_empty() && !dark_fallback { &ACCENTS[2] } else { &ACCENTS[0] });
    let style = STYLES.iter().find(|x| x.id == st).unwrap_or(&STYLES[0]);
    build(base, accent, style)
}

/// Inline CSS that sets every colour variable of the stylesheet.
pub fn css(t: &Theme) -> String {
    CSS_VARS.iter().zip(t.colors.iter()).map(|(k, v)| format!("{k}:{v};")).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_is_midnight_purple_material() {
        let t = parse("", true);
        assert_eq!(t.spec(), "midnight:purple:material");
        assert_eq!(t.colors[0], "#B388FF");
        assert_eq!(t.bg(), "#000000");
        assert_eq!(parse("", false).spec(), "white:cyan:material");
    }

    #[test]
    fn every_combination_builds_with_readable_text() {
        for b in BASES.iter() {
            for a in ACCENTS.iter() {
                let t = build(b, a, &STYLES[0]);
                assert!(t.colors.iter().all(|c| c.len() == 7 && c.starts_with('#')), "{}", t.spec());
                // text on the accent and on the background must contrast
                let (p, on_p) = (luminance(&t.colors[0]), luminance(&t.colors[1]));
                assert!((p - on_p).abs() > 0.3, "{} on-primary contrast", t.spec());
                assert!((luminance(t.bg()) - luminance(&t.colors[8])).abs() > 0.7, "{} text contrast", t.spec());
            }
        }
    }

    #[test]
    fn old_theme_ids_still_work() {
        assert_eq!(parse("forest", true).spec(), "midnight:green:material");
        assert_eq!(parse("slate", true).spec(), "lightgray:blue:material");
        assert_eq!(parse("darkgray:pink:glass", true).spec(), "darkgray:pink:glass");
    }

    #[test]
    fn mixing() {
        assert_eq!(mix("#000000", "#FFFFFF", 0.5), "#808080");
        assert_eq!(ink("#FFD54F"), "#000000");
        assert_eq!(ink("#1565C0"), "#FFFFFF");
    }
}
