import { cn } from "cn"
import { PencilIcon } from "lucide-react"
import { FC } from "react"
import { useOnlineOnly } from "@dewey/components/generic/online-only"
import { Button } from "@dewey/components/ui/button"

export const EditButton: FC<{ onPress: () => void }> = ({ onPress }) => {
  const edit = useOnlineOnly(onPress)
  return (
    <Button variant="secondary" onPress={edit.run} className={cn("max-sm:w-11 max-sm:px-0", edit.offlineClass)}>
      <PencilIcon className="sm:mr-2" />
      <span className="max-sm:sr-only">Edit</span>
    </Button>
  )
}
