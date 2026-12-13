import { motion, MotionValue, useTransform } from "motion/react"
import { FC } from "react"
import { toReadableTime } from "./track/track-time-format"

export const PlaybackTime: FC<{ seconds: MotionValue<number> }> = ({ seconds }) => (
  <motion.span>{useTransform(seconds, toReadableTime)}</motion.span>
)
