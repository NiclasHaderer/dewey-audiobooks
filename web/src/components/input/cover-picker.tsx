import { FC, useRef } from "react"
import { CoverPlaceholder } from "@dewey/components/generic/cover-placeholder"
import { ResponsiveImage } from "@dewey/components/responsive-image"
import { Button } from "@dewey/components/ui/button"
import { useCoverSrc } from "@dewey/downloads"
import { toBase64 } from "@dewey/utils/utils"

export const CoverPicker: FC<{
  alt: string
  value: string | null | undefined
  onChange: (cover: string) => void
}> = ({ alt, value, onChange }) => {
  const imageRef = useRef<HTMLInputElement>(null)
  const cover = useCoverSrc()
  const openPicker = () => imageRef.current && imageRef.current.click()
  return (
    <div className="flex items-center justify-center pr-2">
      <div className="flex flex-col">
        {value ? (
          <ResponsiveImage
            className="h-52 min-h-52 w-52 min-w-52 cursor-pointer rounded-md lg:h-72 lg:min-h-72 lg:w-72 lg:min-w-72"
            src={cover(value) ?? ""}
            alt={alt}
            onClick={openPicker}
          />
        ) : (
          <button type="button" aria-label="Upload image" onClick={openPicker} className="cursor-pointer">
            <CoverPlaceholder className="size-52 rounded-md lg:size-72" />
          </button>
        )}
        <input
          className="hidden"
          ref={imageRef}
          type="file"
          accept="image/*"
          onChange={async () => {
            const file = imageRef.current!.files![0]
            onChange(await toBase64(file))
          }}
        />
        <Button variant="secondary" className="mt-2 self-center" onPress={openPicker}>
          Upload image
        </Button>
      </div>
    </div>
  )
}
