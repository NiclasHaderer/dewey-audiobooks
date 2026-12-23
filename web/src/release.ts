// The git tag this build was released with. Not in const.ts, because Node also loads that, and it has no import.meta.env.
export const RELEASE = import.meta.env.VITE_RELEASE ?? "dev"
