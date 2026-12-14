use std::io;

use clap::CommandFactory;
use clap_complete::{Shell, generate};

use crate::Cli;

pub fn run(shell: Shell) -> io::Result<()> {
    let mut cmd = Cli::command();
    generate(shell, &mut cmd, "krapy", &mut io::stdout());
    Ok(())
}
