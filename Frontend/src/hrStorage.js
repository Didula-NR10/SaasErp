const STORAGE_KEY = 'saas2-hr-data'
export const COMMISSION_CATEGORIES = ['Phones', 'Laptops', 'Accessories']

function emptyHrData() {
  return {
    employees: [],
    commissionRates: Object.fromEntries(COMMISSION_CATEGORIES.map((category) => [category, 0])),
  }
}

function canonicalHrData(data) {
  const own = (value, key) => value !== null && typeof value === 'object' && Object.hasOwn(value, key)
  if (!own(data, 'employees') || !Array.isArray(data.employees) || !own(data, 'commissionRates')) {
    throw new Error('HR and commission data is invalid')
  }
  const employees = data.employees.map((employee) => {
    if (!['id', 'name', 'employeeCode'].every((key) => own(employee, key) && typeof employee[key] === 'string')) {
      throw new Error('HR and commission data is invalid')
    }
    return { id: employee.id, name: employee.name, employeeCode: employee.employeeCode }
  })
  const commissionRates = Object.fromEntries(COMMISSION_CATEGORIES.map((category) => {
    if (!own(data.commissionRates, category) || !Number.isFinite(data.commissionRates[category]) || data.commissionRates[category] < 0) {
      throw new Error('HR and commission data is invalid')
    }
    return [category, data.commissionRates[category]]
  }))
  return { employees, commissionRates }
}

export function readHrData() {
  const stored = localStorage.getItem(STORAGE_KEY)
  return stored ? canonicalHrData(JSON.parse(stored)) : emptyHrData()
}

function writeHrData(data) {
  const canonical = canonicalHrData(data)
  localStorage.setItem(STORAGE_KEY, JSON.stringify(canonical))
  return canonical
}

export function saveEmployee(name, employeeCode) {
  const normalizedName = name.trim()
  const normalizedCode = employeeCode.trim()
  if (!normalizedName) throw new Error('Employee name is required')

  const data = readHrData()
  if (data.employees.some((employee) =>
    employee.name.toLocaleLowerCase() === normalizedName.toLocaleLowerCase()
    || (normalizedCode && employee.employeeCode.toLocaleLowerCase() === normalizedCode.toLocaleLowerCase()),
  )) {
    throw new Error('An employee with that name or ID already exists')
  }

  data.employees.push({
    id: `employee-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    name: normalizedName,
    employeeCode: normalizedCode,
  })
  return writeHrData(data)
}

export function saveCommissionRates(commissionRates) {
  const data = readHrData()
  data.commissionRates = Object.fromEntries(
    COMMISSION_CATEGORIES.map((category) => {
      if (!Object.hasOwn(commissionRates, category)) throw new Error('Commission rate is missing')
      return [category, Number(commissionRates[category])]
    }),
  )
  return writeHrData(data)
}
