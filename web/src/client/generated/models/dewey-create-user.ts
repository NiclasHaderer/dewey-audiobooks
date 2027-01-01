export interface DeweyCreateUser<PERMISSIONS> {
  ownPassword: string
  password: string
  permissions: PERMISSIONS
  username: string
}
