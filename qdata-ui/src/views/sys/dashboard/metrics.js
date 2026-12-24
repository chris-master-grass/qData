// Use the server's calendar, including when the browser is in a different time zone.
export function dailyValues(dates, metric, field) {
  if (metric?.state !== 'ok') return []
  return dates.map(date => {
    const row = metric.data.find(item => Number(item.dayNumber) === Number(date.slice(-2)))
    return row ? row[field] ?? null : 0
  })
}

export function weeklyChange(total, labels) {
  if (!total) return { text: '—' }
  const recent = Number(total.recent)
  const previous = Number(total.previous)
  if (recent === previous) return { text: labels.steady }
  if (!previous) return { text: labels.fresh }
  const percent = Math.abs((recent - previous) * 100 / previous)
  return { text: Number(percent.toFixed(1)) + '%', direction: recent > previous ? 'up' : 'down' }
}

export function dashboardFailure(error, online) {
  if (!online) return 'offline'
  const status = Number(error?.response?.status ?? error?.code)
  if ([401, 403].includes(status)) return 'denied'
  if ([408, 504].includes(status) || ['ECONNABORTED', 'ETIMEDOUT'].includes(error?.code)) return 'timeout'
  return 'unavailable'
}
