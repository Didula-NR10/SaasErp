import { NAV_GROUPS, ROLES } from './data.js'

const STORAGE_KEY = 'saas2-role-definitions'
const groupIds = new Set(NAV_GROUPS.map((group) => group.id))
const pageIds = new Set(NAV_GROUPS.flatMap((group) => group.items.map(([itemId]) => itemId)))

function isRoleDefinition(value) {
  return value && typeof value === 'object' && !Array.isArray(value)
    && ['groups', 'items', 'home', 'reports'].every((key) => Object.hasOwn(value, key))
    && Array.isArray(value.groups)
    && [...value.groups].every((groupId) => groupIds.has(groupId))
    && Array.isArray(value.items)
    && [...value.items].every((itemId) => pageIds.has(itemId))
    && typeof value.home === 'boolean'
    && typeof value.reports === 'boolean'
}

function safeName(name) {
  return Boolean(name.trim()) && !['__proto__', 'constructor', 'prototype'].includes(name.trim().toLowerCase())
}

function canonical(permissions) {
  return { groups: [...permissions.groups], items: [...permissions.items], home: permissions.home, reports: permissions.reports }
}

function defaults() {
  return Object.assign(Object.create(null), Object.fromEntries(Object.entries(ROLES).map(([name, permissions]) => [name, canonical(permissions)])))
}

export function readRoleDefinitions() {
  const stored = localStorage.getItem(STORAGE_KEY)
  if (!stored) return defaults()

  const parsed = JSON.parse(stored)
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new Error('Saved role permissions are invalid')
  }

  const roleDefinitions = defaults()
  Object.entries(parsed).forEach(([name, permissions]) => {
    if (!safeName(name)) throw new Error('Saved role name is invalid')
    if (name !== 'Owner' && name.trim() && isRoleDefinition(permissions)) {
      roleDefinitions[name] = canonical(permissions)
    }
  })
  roleDefinitions.Owner = canonical(ROLES.Owner)
  return roleDefinitions
}

export function saveRoleDefinitions(roleDefinitions) {
  const savedDefinitions = Object.fromEntries(
    Object.entries(roleDefinitions)
      .filter(([name]) => name !== 'Owner')
      .map(([name, permissions]) => {
        if (!safeName(name) || !isRoleDefinition(permissions)) {
          throw new Error(`Permissions for "${name}" are invalid`)
        }
        return [name, canonical(permissions)]
      }),
  )
  localStorage.setItem(STORAGE_KEY, JSON.stringify(savedDefinitions))
  return Object.assign(defaults(), savedDefinitions)
}
