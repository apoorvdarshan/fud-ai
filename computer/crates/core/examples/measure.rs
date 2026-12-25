//! Time and memory of the diary with three years in it:
//! `cargo run --release -p fud-core --example measure -- make FOLDER`, then the same with a view's name for `make`.
use std::{path::Path, time::Instant};

use chrono::{Days, Local, NaiveDate};
use fud_types::{Value, json};

/// Resident memory in MB.
fn memory() -> f64 {
    let id = std::process::id().to_string();
    let text = std::process::Command::new("ps")
        .args(["-o", "rss=", "-p", &id])
        .output();
    let text = text.map(|it| String::from_utf8_lossy(&it.stdout).trim().to_string());
    text.ok()
        .and_then(|text| text.parse::<f64>().ok())
        .unwrap_or(0.0)
        / 1024.0
}

/// The example's 90 days, 13 times.
async fn make(folder: &Path) -> anyhow::Result<()> {
    let diary = fud_core::open(folder)?;
    fud_core::demo::fill(diary.as_ref()).await?;
    let backup = diary.act("backup", json!({})).await;
    let mut file: Value = serde_json::from_str(backup["text"].as_str().unwrap_or_default())?;
    let rows = file["rows"].as_array().cloned().unwrap_or_default();
    let mut all = rows.clone();
    for round in 1..=12_i64 {
        for row in &rows {
            let mut row = row.clone();
            let (kind, id) = (
                row[0].as_str().unwrap_or_default(),
                row[1].as_str().unwrap_or_default(),
            );
            let id = match kind {
                "workout" => (id.parse::<NaiveDate>()? - Days::new(round as u64 * 90)).to_string(),
                "food" | "water" | "weight" | "body_fat" | "measurement" | "fast" => {
                    format!("{id}-{round}")
                }
                _ => continue,
            };
            (row[1], row[2]["id"]) = (json!(id), json!(id));
            for key in ["at", "start", "end"] {
                if let Some(at) = row[2][key].as_i64() {
                    row[2][key] = json!(at - round * 90 * 86_400_000);
                }
            }
            all.push(row);
        }
    }
    file["rows"] = json!(all);
    let done = diary
        .act("restore", json!({ "text": file.to_string() }))
        .await;
    println!("{}", done["message"]);
    Ok(())
}

async fn photo(folder: &Path) -> anyhow::Result<()> {
    for (wide, high) in [(1600, 1200), (4032, 3024)] {
        let mut data = Vec::new();
        let picture = image::RgbImage::from_fn(wide, high, |x, y| {
            image::Rgb([(x ^ y) as u8, (y / 9) as u8, (x / 9) as u8])
        });
        picture.write_with_encoder(image::codecs::jpeg::JpegEncoder::new(&mut data))?;
        drop(picture);
        let diary = fud_core::open(folder)?;
        let kept = diary
            .add_photo(fud_types::Photo {
                data,
                mime: "image/jpeg".into(),
            })
            .await;
        let id = format!("{}?small", kept["id"].as_str().unwrap_or_default());
        for time in ["first", "again"] {
            let start = Instant::now();
            let size = diary.photo(&id).await.map_or(0, |photo| photo.data.len());
            println!(
                "{wide} x {high} small, {time}: {:.1?}, {} KB",
                start.elapsed(),
                size / 1024
            );
        }
    }
    Ok(())
}

#[tokio::main(flavor = "current_thread")]
async fn main() -> anyhow::Result<()> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let [name, folder] = args.as_slice() else {
        anyhow::bail!("measure make|VIEW FOLDER")
    };
    if name == "make" {
        return make(Path::new(folder)).await;
    }
    if name == "photo" {
        return photo(Path::new(folder)).await;
    }
    let before = memory();
    let start = Instant::now();
    let diary = fud_core::open(Path::new(folder))?;
    let opened = start.elapsed();
    let long_ago = (Local::now().date_naive() - Days::new(1095)).to_string();
    let args = match name.as_str() {
        "progress-all" => json!({ "from": long_ago }),
        "home-old" => json!({ "date": long_ago }),
        "reference" => json!({ "tab": "reference", "query": "rice" }),
        _ => json!({}),
    };
    let view = match name.as_str() {
        "reference" => "library",
        name => name.split('-').next().unwrap_or(name),
    };
    let start = Instant::now();
    let answer = diary.view(view, args.clone()).await;
    let first = start.elapsed();
    let start = Instant::now();
    diary.view(view, args).await;
    println!(
        "{name:13} open {opened:>8.1?}  first {first:>9.1?}  again {:>9.1?}  memory {before:.1} -> {:.1} MB  answer {} KB",
        start.elapsed(),
        memory(),
        answer.to_string().len() / 1024
    );
    if std::env::var_os("IDLE").is_some() {
        tokio::time::sleep(std::time::Duration::from_secs(100)).await;
        let id = std::process::id().to_string();
        let cpu = std::process::Command::new("ps")
            .args(["-o", "cputime=", "-p", &id])
            .output()?;
        println!(
            "after 100 idle seconds {:.1} MB, CPU time in all {}",
            memory(),
            String::from_utf8_lossy(&cpu.stdout).trim()
        );
    }
    Ok(())
}
