export interface UserProfile {
  name: string
  email: string
  role: string
  username: string
}

const ROLE_LABELS: Record<string, string> = {
  CHAIN_ADMIN: 'Admin Toàn Chuỗi',
  ROLE_CHAIN_ADMIN: 'Admin Toàn Chuỗi',
  CHAIN_EXECUTIVE: 'Ban Giám Đốc Chuỗi',
  ROLE_CHAIN_EXECUTIVE: 'Ban Giám Đốc Chuỗi',
  REGION_MANAGER: 'Quản Lý Vùng',
  ROLE_REGION_MANAGER: 'Quản Lý Vùng',
  PROPERTY_MANAGER: 'Tổng Quản Lý',
  ROLE_PROPERTY_MANAGER: 'Tổng Quản Lý',
  DEPARTMENT_MANAGER: 'Trưởng Bộ Phận',
  ROLE_DEPARTMENT_MANAGER: 'Trưởng Bộ Phận',
  SALES_GROUP: 'Kinh Doanh Đoàn',
  ROLE_SALES_GROUP: 'Kinh Doanh Đoàn',
  FINANCE: 'Kế Toán / Tài Chính',
  ROLE_FINANCE: 'Kế Toán / Tài Chính',
  F_AND_B: 'Ẩm Thực (F&B)',
  ROLE_F_AND_B: 'Ẩm Thực (F&B)',
  RECEPTIONIST: 'Lễ Tân',
  ROLE_RECEPTIONIST: 'Lễ Tân',
  HOUSEKEEPING: 'Buồng Phòng',
  ROLE_HOUSEKEEPING: 'Buồng Phòng',
  MAINTENANCE: 'Kỹ Thuật / Bảo Trì',
  ROLE_MAINTENANCE: 'Kỹ Thuật / Bảo Trì',
  ENGINEERING: 'Kỹ Thuật / Bảo Trì',
  ROLE_ENGINEERING: 'Kỹ Thuật / Bảo Trì',
  CUSTOMER: 'Khách Hàng',
  ROLE_CUSTOMER: 'Khách Hàng',
}

export interface JwtPayload {
  name?: string
  given_name?: string
  family_name?: string
  preferred_username?: string
  sub?: string
  email?: string
  realm_access?: {
    roles?: string[]
  }
  [key: string]: unknown
}

export function parseJwt(token: string): JwtPayload | null {
  try {
    const parts = token.split('.')
    if (parts.length < 2) return null

    const base64Url = parts[1]
    const base64 = base64Url.replace(/-/g, '+').replace(/_/g, '/')
    const jsonPayload = decodeURIComponent(
      window
        .atob(base64)
        .split('')
        .map((c) => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2))
        .join('')
    )
    return JSON.parse(jsonPayload)
  } catch (error) {
    console.error('Lỗi khi parse JWT token:', error)
    return null
  }
}

export function getUserProfile(): UserProfile | null {
  const token = localStorage.getItem('auth_token')
  if (!token) return null

  const payload = parseJwt(token)
  if (!payload) return null

  // Trích xuất vai trò từ realm_access.roles
  const realmRoles: string[] = payload.realm_access?.roles || []
  let matchedRole = 'Nhân viên'
  for (const r of realmRoles) {
    if (ROLE_LABELS[r]) {
      matchedRole = ROLE_LABELS[r]
      break
    }
  }

  const name =
    payload.name ||
    [payload.given_name, payload.family_name].filter(Boolean).join(' ') ||
    payload.preferred_username ||
    'Người dùng'

  const email = payload.email || 'Chưa cập nhật email'
  const username = payload.preferred_username || payload.sub || ''

  return {
    name,
    email,
    role: matchedRole,
    username,
  }
}

export function getUserRoles(): string[] {
  const token = localStorage.getItem('auth_token')
  if (!token) return []

  const payload = parseJwt(token)
  if (!payload) return []

  const roles: string[] = payload.realm_access?.roles || []
  return roles.map((r) => r.replace(/^ROLE_/, ''))
}

export function hasAnyRole(requiredRoles?: string[]): boolean {
  if (!requiredRoles || requiredRoles.length === 0) {
    return true
  }

  const userRoles = getUserRoles()
  if (userRoles.length === 0) {
    return false
  }

  if (userRoles.includes('CHAIN_ADMIN')) {
    return true
  }

  const normalizedRequired = requiredRoles.map((r) => r.replace(/^ROLE_/, ''))
  return userRoles.some((role) => normalizedRequired.includes(role))
}

const DASHBOARD_ROLES = [
  'CHAIN_ADMIN',
  'CHAIN_EXECUTIVE',
  'REGION_MANAGER',
  'PROPERTY_MANAGER',
  'FINANCE',
  'DEPARTMENT_MANAGER',
  'RECEPTIONIST',
]

export function getDefaultLandingRoute(roles: string[] = getUserRoles()): string {
  if (roles.some((r) => DASHBOARD_ROLES.includes(r))) {
    return '/dashboard'
  }
  if (roles.includes('SALES_GROUP')) {
    return '/admin/groups'
  }
  if (roles.includes('F_AND_B')) {
    return '/operation/room-service'
  }
  if (roles.includes('HOUSEKEEPING')) {
    return '/operation/housekeeping'
  }
  if (roles.includes('ENGINEERING') || roles.includes('MAINTENANCE')) {
    return '/inventory/rooms'
  }
  return '/portal/search'
}

