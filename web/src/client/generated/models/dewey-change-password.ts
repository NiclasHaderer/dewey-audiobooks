export interface DeweyChangePassword {
  logoutOtherDevices: boolean
  newPassword: string
  ownPassword: string
  revokeAccessTokens: boolean
}
