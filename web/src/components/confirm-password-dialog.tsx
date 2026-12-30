import { FC, ReactNode } from "react"
import { FieldGroup } from "@dewey/components/input/field-line"
import { OwnPassword, requirePassword } from "@dewey/components/input/own-password"
import { TitledDialog } from "@dewey/components/titled-dialog"
import { Button } from "@dewey/components/ui/button"
import { DialogClose, DialogDescription, DialogFooter } from "@dewey/components/ui/dialog"
import { Form, useForm } from "@dewey/hooks/use-form"

export const ConfirmPasswordDialog: FC<{
  isOpen: boolean
  onClose: () => void
  title: string
  description: ReactNode
  action: string
  isPending: boolean
  onConfirm: (password: string) => void
}> = ({ isOpen, onClose, title, description, action, isPending, onConfirm }) => {
  const form = useForm({ password: "" }, { keepWhitespace: ["password"], validate: { password: requirePassword } })
  return (
    <TitledDialog isOpen={isOpen} onOpenChange={open => !open && onClose()} title={title} className="sm:max-w-lg">
      <Form form={form} onSubmit={({ password }) => onConfirm(password)}>
        <DialogDescription className="mb-4">{description}</DialogDescription>
        <FieldGroup>
          <OwnPassword name="password" />
        </FieldGroup>
        <DialogFooter>
          <DialogClose>Cancel</DialogClose>
          <Button type="submit" variant="destructive" isDisabled={isPending}>
            {action}
          </Button>
        </DialogFooter>
      </Form>
    </TitledDialog>
  )
}
