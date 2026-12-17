const atVenue = (options: Intl.DateTimeFormatOptions) =>
  new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Jakarta', ...options });

const weekday = atVenue({ weekday: 'short' });
const day = atVenue({ day: 'numeric' });
const month = atVenue({ month: 'short' });
const time = atVenue({ hour: 'numeric', minute: '2-digit' });

export function formatEventDate(datetime: string) {
  const date = new Date(datetime);
  return {
    weekday: weekday.format(date),
    day: day.format(date),
    month: month.format(date),
    time: time.format(date),
  };
}
