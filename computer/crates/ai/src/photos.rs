//! Photos as the AI services want them: upright JPEGs of a sensible size.
use std::{io::Cursor, sync::Arc};

use fud_types::{Photo, platform};
use image::{DynamicImage, ImageDecoder, ImageReader, codecs::jpeg::JpegEncoder};

use crate::error::{Kind, Result};

const LONGEST_SIDE: u32 = 1600;
const QUALITY: u8 = 82;

pub async fn prepare(photos: Vec<Photo>) -> Result<Arc<[Photo]>> {
    if photos.is_empty() {
        return Ok(Arc::default());
    }
    let work =
        platform::spawn_blocking(move || photos.iter().map(one).collect::<Result<Vec<Photo>>>());
    Ok(work.await.map_err(|_| Kind::Photo)??.into())
}

fn one(photo: &Photo) -> Result<Photo> {
    let jpeg = shrink(&photo.data).ok_or(Kind::Photo)?;
    Ok(Photo {
        data: jpeg,
        mime: "image/jpeg".into(),
    })
}

fn shrink(data: &[u8]) -> Option<Vec<u8>> {
    let mut reader = ImageReader::new(Cursor::new(data))
        .with_guessed_format()
        .ok()?;
    // The defaults stop pictures made to fill the memory.
    reader.limits(image::Limits::default());
    let mut decoder = reader.into_decoder().ok()?;
    let turn = decoder.orientation().ok()?;
    let mut picture = DynamicImage::from_decoder(decoder).ok()?;
    if picture.width().max(picture.height()) > LONGEST_SIDE {
        picture = picture.resize(
            LONGEST_SIDE,
            LONGEST_SIDE,
            image::imageops::FilterType::Triangle,
        );
    }
    picture.apply_orientation(turn);
    let mut jpeg = Vec::new();
    // Nothing of the original file is copied, so its place and camera stay private.
    JpegEncoder::new_with_quality(&mut jpeg, QUALITY)
        .encode_image(&picture.to_rgb8())
        .ok()?;
    Some(jpeg)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn large_photos_become_small_jpegs() {
        let mut png = Vec::new();
        DynamicImage::new_rgba8(3200, 800)
            .write_to(&mut Cursor::new(&mut png), image::ImageFormat::Png)
            .unwrap();
        let ready = prepare(vec![Photo {
            data: png,
            mime: "image/png".into(),
        }])
        .await
        .unwrap();
        let picture = image::load_from_memory(&ready[0].data).unwrap();
        assert_eq!(
            (picture.width(), picture.height(), ready[0].mime.as_str()),
            (1600, 400, "image/jpeg")
        );
        assert!(
            prepare(vec![Photo {
                data: b"no".to_vec(),
                mime: "image/png".into()
            }])
            .await
            .is_err()
        );
    }
}
