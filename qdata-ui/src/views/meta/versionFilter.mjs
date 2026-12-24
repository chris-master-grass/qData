// Metadata stores major, minor and patch in groups of three decimal digits.
export function versionFilter(params, key) {
  const value = String(params[key] ?? '').trim()
  const result = { ...params }
  if (!value) {
    delete result[key]
    return result
  }
  const groups = /^v?(\d{1,4})\.(\d{1,3})\.(\d{1,3})$/i.exec(value)
  const number = groups
    ? Number(groups[1]) * 1000000 + Number(groups[2]) * 1000 + Number(groups[3])
    : /^\d{1,10}$/.test(value) ? Number(value) : NaN
  // An invalid version must not drop the filter and show all versions.
  result[key] = Number.isInteger(number) && number <= 2147483647 ? number : -1
  return result
}
