//! Local calendar days and clock times.
use chrono::{
    DateTime, Datelike, Days, Local, LocalResult, NaiveDate, NaiveTime, TimeZone, Timelike,
};

pub type Now = DateTime<Local>;

pub fn iso(day: NaiveDate) -> String {
    day.format("%Y-%m-%d").to_string()
}

pub fn add(day: NaiveDate, days: i64) -> NaiveDate {
    let step = Days::new(days.unsigned_abs());
    if days < 0 {
        day.checked_sub_days(step)
    } else {
        day.checked_add_days(step)
    }
    .unwrap_or(day)
}

pub fn between(from: NaiveDate, to: NaiveDate) -> i64 {
    (to - from).num_days()
}

/// `yyyy-MM-dd` only.
pub fn parse(text: &str) -> Option<NaiveDate> {
    let mut parts = text.split('-');
    let (year, month, day) = (parts.next()?, parts.next()?, parts.next()?);
    if parts.next().is_some()
        || year.len() != 4
        || month.is_empty()
        || month.len() > 2
        || day.is_empty()
        || day.len() > 2
    {
        return None;
    }
    NaiveDate::from_ymd_opt(year.parse().ok()?, month.parse().ok()?, day.parse().ok()?)
}

pub fn local(ms: i64) -> Now {
    Local
        .timestamp_millis_opt(ms)
        .single()
        .unwrap_or_else(|| Local.timestamp_nanos(0))
}

pub fn day_of(ms: i64) -> NaiveDate {
    local(ms).date_naive()
}

/// The moment a day and clock time name. A time the clocks skip moves on by as much as they did,
/// and one that comes twice is the first.
pub fn at(day: NaiveDate, time: NaiveTime) -> i64 {
    at_in(&Local, day, time)
}

pub fn at_in<Zone: TimeZone>(zone: &Zone, day: NaiveDate, time: NaiveTime) -> i64 {
    let wall = day.and_time(time);
    // Up to a day back, as Samoa once skipped a whole one.
    for minutes in 0..=1441 {
        let back = chrono::Duration::minutes(minutes);
        match zone.from_local_datetime(&(wall - back)) {
            LocalResult::Single(date) if minutes == 0 => return date.timestamp_millis(),
            LocalResult::Ambiguous(date, _) if minutes == 0 => return date.timestamp_millis(),
            LocalResult::Single(date) | LocalResult::Ambiguous(_, date) => {
                return (date + back).timestamp_millis();
            }
            LocalResult::None => {}
        }
    }
    wall.and_utc().timestamp_millis()
}

pub fn start(day: NaiveDate) -> i64 {
    at(day, NaiveTime::MIN)
}

pub fn clock(ms: i64) -> String {
    local(ms).format("%H:%M").to_string()
}

/// Minutes after midnight as "07:30".
pub fn minutes_text(minute: i64) -> String {
    format!("{:02}:{:02}", minute / 60, minute % 60)
}

pub fn minute_of_day(ms: i64) -> i64 {
    let time = local(ms);
    i64::from(time.hour() * 60 + time.minute())
}

pub fn iso_time(ms: i64) -> String {
    local(ms).to_rfc3339_opts(chrono::SecondsFormat::Secs, true)
}

/// 1 = Monday … 7 = Sunday.
pub fn weekday(day: NaiveDate) -> i64 {
    i64::from(day.weekday().number_from_monday())
}

pub fn age(birthday: NaiveDate, today: NaiveDate) -> i64 {
    let had = (today.month(), today.day()) >= (birthday.month(), birthday.day());
    i64::from(today.year() - birthday.year()) - i64::from(!had)
}
