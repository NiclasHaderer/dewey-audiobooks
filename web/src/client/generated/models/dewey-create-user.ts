export interface DeweyCreateUser<PERMISSIONS> {
  currentPassword: string
  password: string
  permissions: PERMISSIONS
  username: string
}
