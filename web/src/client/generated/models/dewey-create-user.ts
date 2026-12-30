export interface DeweyCreateUser<PERMISSIONS> {
  password: string
  permissions: PERMISSIONS
  username: string
}
