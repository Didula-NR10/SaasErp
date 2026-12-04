// Same optional, trimmed grammar as the former POS/supplier regex; one linear pass.
export function isOptionalEmail(value) {
  const email = value.trim()
  if (!email) return true
  let at = -1
  let internalDot = false
  for (let index = 0; index < email.length; index += 1) {
    const char = email[index]
    if (/\s/.test(char)) return false
    if (char === '@') {
      if (at !== -1 || index === 0) return false
      at = index
    } else if (char === '.' && at !== -1 && index > at + 1 && index < email.length - 1) {
      internalDot = true
    }
  }
  return at !== -1 && internalDot
}
