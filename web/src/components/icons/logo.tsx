import { ImgHTMLAttributes } from "react"

export const Logo = (props: ImgHTMLAttributes<HTMLImageElement>) => <img src="/logo.svg" alt="" {...props} />

export const AppIcon = (props: ImgHTMLAttributes<HTMLImageElement>) => <img src="/favicon.svg" alt="" {...props} />
