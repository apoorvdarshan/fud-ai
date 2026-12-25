//! The same few date ranges for every screen, so one answer of the phone serves many of them.
use chrono::{Datelike, Days, NaiveDate};
use fud_types::{Value, json};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Range {
    pub from: NaiveDate,
    pub to: NaiveDate,
}

impl Range {
    pub fn day(day: NaiveDate) -> Self {
        Self { from: day, to: day }
    }

    pub fn args(self) -> Value {
        json!({ "from": self.from.to_string(), "to": self.to.to_string() })
    }

    pub fn with(self, key: &str, value: &str) -> Value {
        let mut args = self.args();
        args[key] = value.into();
        args
    }
}

fn all(first: Range, to: NaiveDate, range_of: impl Fn(NaiveDate) -> Range) -> Vec<Range> {
    std::iter::successors(Some(first), |range| Some(range_of(range.to + Days::new(1))))
        .take_while(|range| range.from <= to)
        .collect()
}

fn ending_before(from: NaiveDate, year: i32, month: u32) -> Range {
    let next = NaiveDate::from_ymd_opt(
        year + i32::from(month > 12),
        if month > 12 { month - 12 } else { month },
        1,
    );
    Range {
        from,
        to: next.unwrap_or(from + Days::new(28)) - Days::new(1),
    }
}

pub fn month(day: NaiveDate) -> Range {
    ending_before(
        day - Days::new(u64::from(day.day0())),
        day.year(),
        day.month() + 1,
    )
}

/// January to June, or July to December.
pub fn half(day: NaiveDate) -> Range {
    let first = if day.month() <= 6 { 1 } else { 7 };
    ending_before(
        NaiveDate::from_ymd_opt(day.year(), first, 1).unwrap_or(day),
        day.year(),
        first + 6,
    )
}

/// Monday to Sunday.
pub fn week(day: NaiveDate) -> Range {
    let from = day - Days::new(u64::from(day.weekday().num_days_from_monday()));
    Range {
        from,
        to: from + Days::new(6),
    }
}

pub fn months(from: NaiveDate, to: NaiveDate) -> Vec<Range> {
    all(month(from), to, month)
}

pub fn halves(from: NaiveDate, to: NaiveDate) -> Vec<Range> {
    all(half(from), to, half)
}

pub fn weeks(from: NaiveDate, to: NaiveDate) -> Vec<Range> {
    all(week(from), to, week)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ranges_cover_every_day_once() {
        let day = |text: &str| text.parse::<NaiveDate>().unwrap();
        let range = |from, to| Range {
            from: day(from),
            to: day(to),
        };
        assert_eq!(month(day("2026-12-25")), range("2026-12-01", "2026-12-31"));
        assert_eq!(month(day("2028-02-10")), range("2028-02-01", "2028-02-29"));
        assert_eq!(half(day("2026-12-25")), range("2026-07-01", "2026-12-31"));
        assert_eq!(half(day("2026-06-30")), range("2026-01-01", "2026-06-30"));
        assert_eq!(week(day("2026-12-25")), range("2026-12-21", "2026-12-27"));
        assert_eq!(months(day("2026-11-30"), day("2027-01-01")).len(), 3);
        assert_eq!(halves(day("2025-12-31"), day("2026-07-01")).len(), 3);
        assert_eq!(weeks(day("2026-12-21"), day("2026-12-28")).len(), 2);
    }
}
