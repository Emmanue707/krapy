use anyhow::Result;

use crate::config;

pub fn run_show() -> Result<()> {
    let p = config::path()?;
    if !p.exists() {
        println!("(no config file yet)");
        println!("path: {}", p.display());
        return Ok(());
    }
    let text = std::fs::read_to_string(&p)?;
    print!("{text}");
    Ok(())
}

pub fn run_path() -> Result<()> {
    println!("{}", config::path()?.display());
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn path_is_under_config_dir() {
        let p = config::path().unwrap();
        assert!(p.ends_with("config.toml"));
    }
}
