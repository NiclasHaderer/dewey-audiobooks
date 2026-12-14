/* eslint-disable @typescript-eslint/no-explicit-any, @typescript-eslint/no-unsafe-assignment */
import {
  ChangeEvent,
  createContext,
  FormHTMLAttributes,
  InputHTMLAttributes,
  ReactNode,
  useContext,
  useEffect,
  useRef,
  useState,
} from "react"
import { useOnMount } from "@dewey/hooks/use-lifecycle.ts"
import { changedFields } from "@dewey/utils/changed-fields"
import { notNullIsh } from "@dewey/utils/utils"

type SubmitError<T extends Record<string, any>> = Partial<{
  [K in keyof T]: string[] | undefined
}>

export interface FormContext<T extends Record<string, any>> {
  fields: T
  setFields: (newValue: Partial<T>) => void
  setAllFields: (newValue: T) => void
  changedFields: () => Partial<T>
  errors: SubmitError<T>
  setErrors: (newValue: Partial<{ [K in keyof T]: string | undefined }>) => void
  hasErrors: () => boolean
  touched: {
    [K in keyof T]: boolean
  }
  getErrors: () => SubmitError<T>
  setTouched: (newValue: Partial<{ [K in keyof T]: boolean }>) => void
  toFormTransformers: {
    [K in keyof T]?: (value: T[K]) => any
  }
  fromFormTransformers: {
    [K in keyof T]?: (value?: string | null) => T[K]
  }
  formValidators: {
    [K in keyof T]?:
      ((value: T[K]) => string | undefined | null | true) | ((value: T[K]) => string | undefined | null | true)[]
  }

  restoreInitial: () => void
  trimChanged: () => T
  markAllAsTouched: () => void
  revalidateAll: () => void
  forceValidateAll: () => void
  readonly contextType: symbol
}

const DEFAULT = Symbol("DEFAULT_FORM_CONTEXT")
const PROVIDED = Symbol("FORM_CONTEXT")
const CONTEXT = createContext<FormContext<Record<any, any>>>({
  fields: {},
  setFields: () => {},
  setAllFields: () => {},
  changedFields: () => ({}),
  errors: {},
  setErrors: () => {},
  touched: {},
  hasErrors: () => false,
  setTouched: () => {},
  getErrors: () => ({}),
  toFormTransformers: {},
  fromFormTransformers: {},
  markAllAsTouched: () => {},
  contextType: DEFAULT,
  restoreInitial: () => {},
  trimChanged: () => ({}),
  formValidators: {},
  revalidateAll: () => {},
  forceValidateAll: () => {},
})

const getFilledObject = <T extends string | symbol | number, V>(state: T[], defaultValue: V): Record<T, V> => {
  return state.reduce(
    (acc, key) => ({
      ...acc,
      [key]: defaultValue,
    }),
    {} as Record<T, V>
  )
}

const useCurrentState = <T = undefined,>(value: T) => {
  const ref = useRef<T>(value)
  const [state, setState] = useState<T>(value)

  return [
    state,
    (newState: T) => {
      ref.current = newState
      setState(newState)
    },
    ref as Readonly<{ current: T }>,
  ] as const
}

export interface FormOptions<T extends Record<string, any>> {
  toForm?: FormContext<T>["toFormTransformers"]
  fromForm?: FormContext<T>["fromFormTransformers"]
  validate?: FormContext<T>["formValidators"]
  reloadOnInitialChange?: boolean
  // Passwords may start or end with a space on purpose
  keepWhitespace?: (keyof T)[]
}

const trimmed = (value: unknown): unknown => {
  if (typeof value === "string") return value.trim()
  if (Array.isArray(value)) return value.map(trimmed)
  if (value && Object.getPrototypeOf(value) === Object.prototype) {
    return Object.fromEntries(Object.entries(value).map(([key, entry]) => [key, trimmed(entry)]))
  }
  return value
}

export const useForm = <T extends Record<string, any>>(
  initialState: T,
  { reloadOnInitialChange, keepWhitespace = [], ...options }: FormOptions<T> = {}
): FormContext<T> => {
  const [fields, setFields, currentFields] = useCurrentState(initialState)
  // What the fields were last seeded with. changedFields diffs against this and not initialState, which follows
  // the entity as it refetches under a form that still holds the older values.
  const seeded = useRef(initialState)
  const seed = (state: T) => {
    seeded.current = state
    setFields(state)
  }
  const [touched, setTouched, currentTouched] = useCurrentState(
    getFilledObject<keyof T, boolean>(Object.keys(initialState), false)
  )
  const [errors, setErrors, currentErrors] = useCurrentState(
    getFilledObject<keyof T, string[] | undefined>(Object.keys(initialState), undefined)
  )

  const validateField = (key: keyof T, value: T[keyof T]): string[] | undefined => {
    const validator = options.validate && options.validate[key]
    if (validator) {
      if (Array.isArray(validator)) {
        const errors = validator
          .map(validator => validator(value))
          .filter(notNullIsh)
          .filter((e): e is string => typeof e !== "boolean")
        if (errors.length > 0) return errors
      } else {
        const error = validator(value)
        if (error && typeof error !== "boolean") return [error]
      }
    }
  }

  const validateFields = (fieldsToValidate: Partial<T>) => {
    const newErrors = getFilledObject<keyof T, string[] | undefined>(Object.keys(fieldsToValidate), undefined)
    for (const key of Object.keys(fieldsToValidate) as (keyof T)[]) {
      newErrors[key] = validateField(key, fieldsToValidate[key] as T[keyof T])
    }
    setErrors({ ...currentErrors.current, ...newErrors })
  }

  useOnMount(() => validateFields(currentFields.current))

  useEffect(() => {
    if (reloadOnInitialChange) {
      seed(initialState)
    }
  }, [initialState, reloadOnInitialChange])

  const markAllAsTouched = () => {
    setTouched(
      Object.keys(touched).reduce(
        (acc, key) => ({
          ...acc,
          [key]: true,
        }),
        {} as Record<keyof T, boolean>
      )
    )
  }

  return {
    fields,
    setFields: (newValue: Partial<T>) => {
      setFields({ ...currentFields.current, ...newValue })
      validateFields(newValue)
    },
    setAllFields: (newValue: T) => {
      setFields({ ...newValue })
      validateFields(newValue)
    },
    changedFields: () => changedFields(seeded.current, currentFields.current),
    errors,
    setErrors: (newValue: Partial<Record<keyof T, string | undefined>>) => {
      setErrors({ ...currentErrors.current, ...newValue })
    },
    hasErrors: () => Object.values(currentErrors.current).some(notNullIsh),
    getErrors: () => {
      return Object.entries(currentErrors.current).reduce(
        (acc, [key, value]) => {
          if (value) {
            acc[key as keyof T] = value
          }
          return acc
        },
        {} as Record<keyof T, string[] | undefined>
      )
    },
    touched,
    setTouched: (newValue: Partial<Record<keyof T, boolean>>) => {
      setTouched({ ...currentTouched.current, ...newValue })
    },
    restoreInitial: () => {
      seed(initialState)
      setTouched(getFilledObject<keyof T, boolean>(Object.keys(initialState), false))
      validateFields(initialState)
    },
    // Only what the user changed, so saving an untouched value that came with spaces does not count as an edit
    trimChanged: () => {
      const keys = Object.keys(changedFields(seeded.current, currentFields.current)) as (keyof T)[]
      const edits = keys
        .filter(key => !keepWhitespace.includes(key))
        .map(key => [key, trimmed(currentFields.current[key])])
      setFields({ ...currentFields.current, ...(Object.fromEntries(edits) as Partial<T>) })
      return currentFields.current
    },
    fromFormTransformers: options.fromForm || {},
    toFormTransformers: options.toForm || {},
    formValidators: options.validate || {},
    markAllAsTouched,
    contextType: PROVIDED,
    revalidateAll: () => validateFields(currentFields.current),
    forceValidateAll: () => {
      markAllAsTouched()
      validateFields(currentFields.current)
    },
  }
}

export const useField = <T extends Record<string, any>, K extends keyof T & string>(
  name: K
): {
  value: T[K]
  setValue: (newValue: T[K]) => void
  formSetValue: (newValue?: string | null) => void
  errors: string[] | undefined
  toForm: ((value: T[K]) => any) | undefined
  touched: boolean
  setTouched: (newValue: boolean) => void
} => {
  const { fields, setFields, touched, setTouched, fromFormTransformers, toFormTransformers, contextType, errors } =
    useContext(CONTEXT)
  if (contextType === DEFAULT) {
    console.error("useField must be used inside a FormProvider")
  }
  if (!(name in fields)) {
    console.error(`Could not find ${name} in form fields. Possible values are: ${Object.values(fields).join(", ")}`)
  }

  return {
    value: fields[name],
    setValue: (newValue: T[K]) => setFields({ [name]: newValue }),
    formSetValue: (newValue?: string | null) => {
      const transform = fromFormTransformers[name]
      setFields({
        [name]: transform ? transform(newValue) : newValue,
      })
    },
    errors: errors[name],
    toForm: toFormTransformers[name],
    touched: touched[name],
    setTouched: (newValue: boolean) => {
      setTouched({ [name]: newValue })
    },
  }
}

export const useFieldUpdater = <T extends Record<string, any>, K extends keyof T & string>(
  field: K
): InputHTMLAttributes<HTMLInputElement> => {
  const { value, formSetValue, setTouched, toForm } = useField<T, K>(field)
  const transformedValue = toForm?.(value) ?? value

  return {
    value: transformedValue ?? "",
    onChange: (e: ChangeEvent<HTMLInputElement>) => {
      formSetValue(e.target.value)
    },
    onBlur: () => {
      setTouched(true)
    },
  }
}

export const Form = <T extends Record<string, any>>({
  form,
  children,
  onSubmit,
  onSubmitError,
  ...props
}: {
  form: FormContext<T>
  children?: ReactNode | undefined
  onSubmit?: (values: T) => void
  onSubmitError?: (errors: SubmitError<T>) => void
} & Omit<FormHTMLAttributes<HTMLFormElement>, "onSubmit">) => (
  <form
    {...props}
    onSubmit={e => {
      e.preventDefault()
      e.stopPropagation()
      const values = form.trimChanged()
      form.forceValidateAll()
      if (form.hasErrors()) {
        form.markAllAsTouched()
        onSubmitError?.(form.getErrors())
        return
      }
      onSubmit?.(values)
    }}
  >
    <CONTEXT.Provider value={form}>{children}</CONTEXT.Provider>
  </form>
)
