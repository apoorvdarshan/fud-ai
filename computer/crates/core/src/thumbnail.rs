//! Small copies of photos for lists, kept in `thumbnails` beside `photos`.
use std::{
    io::Cursor,
    path::Path,
    sync::{Mutex, PoisonError},
};

use image::{
    DynamicImage, ImageDecoder, ImageReader, codecs::jpeg::JpegEncoder, imageops::FilterType,
};

use crate::store;

/// Sharp at 80 points on a screen with three pixels to a point.
const SIDE: u32 = 240;
const MOST_MEMORY: u64 = 256 * 1024 * 1024;
/// One at a time: a full photo needs many megabytes while it is made smaller.
static TURN: Mutex<()> = Mutex::new(());

/// `None` when the photo isn't there or can't be read, such as HEIC.
pub fn read(photo: &Path) -> Option<Vec<u8>> {
    let folder = photo.parent()?.parent()?.join("thumbnails");
    let path = folder.join(photo.file_name()?);
    if let Ok(data) = store::read_file(&path) {
        return Some(data);
    }
    let _turn = TURN.lock().unwrap_or_else(PoisonError::into_inner);
    if let Ok(data) = store::read_file(&path) {
        return Some(data);
    }
    let data = make(&store::read_file(photo).ok()?)?;
    if store::make_private_folder(&folder).is_ok() {
        let _ = store::write_private(&path, &data);
    }
    Some(data)
}

fn make(photo: &[u8]) -> Option<Vec<u8>> {
    let mut reader = ImageReader::new(Cursor::new(photo))
        .with_guessed_format()
        .ok()?;
    let mut limits = image::Limits::default();
    limits.max_alloc = Some(MOST_MEMORY);
    reader.limits(limits);
    let mut decoder = reader.into_decoder().ok()?;
    let orientation = decoder.orientation().ok()?;
    let image = DynamicImage::from_decoder(decoder).ok()?;
    // Quick and rough down to twice the size, then smooth. The shorter side fills the square it is shown in.
    let share = f64::from(SIDE) / f64::from(image.width().min(image.height()).max(1));
    let size = |times: f64| {
        let side = |pixels: u32| ((f64::from(pixels) * share * times).round() as u32).max(1);
        (side(image.width()), side(image.height()))
    };
    let mut small = if share < 0.5 {
        let ((rough_wide, rough_high), (wide, high)) = (size(2.0), size(1.0));
        image
            .thumbnail_exact(rough_wide, rough_high)
            .resize_exact(wide, high, FilterType::Triangle)
    } else if share < 1.0 {
        let (wide, high) = size(1.0);
        image.resize_exact(wide, high, FilterType::Triangle)
    } else {
        image
    };
    small.apply_orientation(orientation);
    let mut data = Vec::new();
    small
        .to_rgb8()
        .write_with_encoder(JpegEncoder::new_with_quality(&mut data, 80))
        .ok()?;
    Some(data)
}
