pub fn run() {
    println!("krapy {}", env!("CARGO_PKG_VERSION"));
    let mut feats = Vec::new();
    #[cfg(feature = "ffmpeg")]
    feats.push("ffmpeg");
    #[cfg(feature = "ffmpeg-static")]
    feats.push("ffmpeg-static");
    #[cfg(feature = "openh264")]
    feats.push("openh264");
    if feats.is_empty() {
        feats.push("none");
    }
    println!("features: {}", feats.join(" "));
}

#[cfg(test)]
mod tests {
    #[test]
    fn version_string_nonempty() {
        let v = env!("CARGO_PKG_VERSION");
        assert!(!v.is_empty());
    }
}
