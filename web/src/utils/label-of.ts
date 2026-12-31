/** Libraries only store names. The name is also shown for a scanner the server does not have anymore. */
export const labelOf = (options: { name: string; label: string }[] | undefined, name: string) =>
  options?.find(option => option.name === name)?.label ?? name
