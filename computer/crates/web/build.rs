//! Packs `public/` for a release: each file once as it is and, when that helps, once per compression,
//! so the server only has to copy bytes. A debug build reads the folder instead, and nothing is packed.
use std::{
    env, fs,
    io::Write,
    path::{Path, PathBuf},
};

use sha2::{Digest, Sha256};

fn main() {
    println!("cargo::rerun-if-changed=public");
    println!("cargo::rustc-check-cfg=cfg(packed)");
    let out = PathBuf::from(env::var_os("OUT_DIR").unwrap());
    let mut list = String::from("&[\n");
    if env::var("PROFILE").as_deref() == Ok("release") {
        println!("cargo::rustc-cfg=packed");
        let root = PathBuf::from(env::var_os("CARGO_MANIFEST_DIR").unwrap()).join("public");
        let mut files = Vec::new();
        find(&root, &mut files);
        files.sort();
        for (number, file) in files.iter().enumerate() {
            let name = file
                .strip_prefix(&root)
                .unwrap()
                .to_str()
                .unwrap()
                .replace('\\', "/");
            let data = fs::read(file).unwrap();
            let tag: String = Sha256::digest(&data)[..8]
                .iter()
                .map(|byte| format!("{byte:02x}"))
                .collect();
            let brotli = smaller(&data, brotli(&data));
            let gzip = smaller(&data, gzip(&data));
            let save = |kind: &str, data: Option<Vec<u8>>| {
                data.map_or("None".into(), |data| {
                    let path = out.join(format!("{number}.{kind}"));
                    fs::write(&path, data).unwrap();
                    format!("Some(include_bytes!({path:?}))")
                })
            };
            let (brotli, gzip) = (save("br", brotli), save("gz", gzip));
            list += &format!(
                "Packed {{ name: {name:?}, tag: {tag:?}, plain: include_bytes!({file:?}), brotli: {brotli}, gzip: {gzip} }},\n"
            );
        }
    }
    fs::write(out.join("public.rs"), list + "]").unwrap();
}

fn find(folder: &Path, files: &mut Vec<PathBuf>) {
    for entry in fs::read_dir(folder).unwrap() {
        let path = entry.unwrap().path();
        if path.is_dir() {
            find(&path, files);
        } else if !path.file_name().unwrap().to_string_lossy().starts_with('.') {
            files.push(path);
        }
    }
}

/// Pictures and fonts are compressed already.
fn smaller(data: &[u8], packed: Vec<u8>) -> Option<Vec<u8>> {
    (packed.len() * 10 < data.len() * 9).then_some(packed)
}

fn brotli(data: &[u8]) -> Vec<u8> {
    let mut writer = brotli::CompressorWriter::new(Vec::new(), 4096, 11, 22);
    writer.write_all(data).unwrap();
    writer.into_inner()
}

fn gzip(data: &[u8]) -> Vec<u8> {
    let mut writer = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::best());
    writer.write_all(data).unwrap();
    writer.finish().unwrap()
}
