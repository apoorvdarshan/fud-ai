#![allow(dead_code)]
pub mod data;
pub mod fake;

use std::sync::Once;

pub use fake::FakePhone;

/// Nothing here may look for phones on a real network.
pub fn stay_home() {
    static ONCE: Once = Once::new();
    ONCE.call_once(fud_link::discover::never_look_around);
}
