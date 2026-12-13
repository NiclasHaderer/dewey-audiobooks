import { SettingsSection } from "@dewey/components/settings/settings-section"
import { QueryView } from "@dewey/components/status-page"
import { Switch } from "@dewey/components/ui/switch"
import { useAppSettings, useUpdateAppSettings } from "@dewey/queries/app-settings-queries"

export const SettingsAppOutlet = () => {
  const update = useUpdateAppSettings()
  return (
    <SettingsSection title="App" description="Shared by every device you sign in on.">
      <QueryView query={useAppSettings()}>
        {saved => {
          const settings = update.isPending ? { ...saved, ...update.variables } : saved
          return (
            <div className="bg-card flex items-center justify-between gap-4 rounded-xl px-4 py-3">
              <div className="flex min-w-0 flex-col gap-0.5">
                <span className="text-sm font-medium">Whole book progress</span>
                <span className="text-muted-foreground text-sm">
                  The seek bar and its times span the whole book instead of the current chapter.
                </span>
              </div>
              <Switch
                aria-label="Whole book progress"
                isSelected={settings.wholeBookProgress}
                onChange={wholeBookProgress => update.mutate({ wholeBookProgress })}
              />
            </div>
          )
        }}
      </QueryView>
    </SettingsSection>
  )
}
