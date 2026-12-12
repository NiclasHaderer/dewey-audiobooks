import { FC } from "react"

export const CoverProgress: FC<{ fraction: number }> = ({ fraction }) => (
  <div className="pointer-events-none absolute inset-x-0 bottom-0 h-1 bg-black/60 backdrop-blur-sm">
    <div
      className="bg-primary h-full rounded-r-full transition-[width] duration-300 ease-linear"
      style={{ width: `${Math.min(1, Math.max(0, fraction)) * 100}%` }}
    />
  </div>
)
