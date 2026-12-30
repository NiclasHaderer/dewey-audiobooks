import { FC } from "react"

export const CoverProgress: FC<{ fraction: number }> = ({ fraction }) => (
  <div className="pointer-events-none absolute inset-x-0 bottom-0 h-0.5 bg-black/60">
    <div
      className="bg-primary h-full rounded-r-full"
      style={{ width: `${Math.min(1, Math.max(0, fraction)) * 100}%` }}
    />
  </div>
)
