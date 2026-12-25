//! Gives the Windows program its icon, its version and what Windows should know about it.
fn main() {
    println!("cargo:rerun-if-changed=build.rs");
    #[cfg(windows)]
    windows();
}

#[cfg(windows)]
fn windows() {
    println!("cargo:rerun-if-changed=icons/app.ico");
    println!("cargo:rerun-if-changed=windows/app.manifest");
    let mut resource = winresource::WindowsResource::new();
    resource
        .set_icon("icons/app.ico")
        .set_manifest_file("windows/app.manifest")
        .set("ProductName", "Fud AI")
        .set("FileDescription", "Fud AI")
        .set("CompanyName", "Apoorv Darshan")
        .set("LegalCopyright", "MIT license")
        .set("OriginalFilename", "fud-ai-desktop.exe");
    resource
        .compile()
        .expect("the icon and version couldn't be put into the program");
}
