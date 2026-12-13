import { registerPlugin, type PluginListenerHandle } from '@capacitor/core'

export type Day = { enabled: boolean; start: number; end: number }
export type Schedule = { name: string; apps: string[]; week?: Day[]; start?: number; end?: number }
type Saved = Schedule & { hours: string; labels: string[] }
export type Profile = { id: string; due: number; current: Saved; target?: Saved }
export type Snapshot = {
  enabled: boolean
  profiles: Profile[]
  tip: string
  start: number
  end: number
  auto: boolean
  disclosure: string
}
export type App = { label: string; pkg: string; icon?: string }
export type Update = {
  version: string
  live: number
  release: string
  message: string
  install: boolean
  busy: boolean
  content: string
  revision: number
  checking: boolean
}
export const native = registerPlugin<{
  snapshot(): Promise<Snapshot>
  access(): Promise<void>
  change(data: { action: 'save' | 'cancel' | 'delete'; id?: string; schedule?: Schedule }): Promise<void>
  apps(): Promise<{ apps: App[] }>
  update(data: { action?: string; enabled?: boolean }): Promise<Update>
  addListener(name: 'resume', fn: () => void): Promise<PluginListenerHandle>
}>('Manat')
export const live = registerPlugin<{
  check(data: { manual: boolean }): Promise<{ pending: boolean }>
  activate(): Promise<void>
  ready(): Promise<void>
  setBusy(data: { busy: boolean }): Promise<void>
}>('LiveUpdate')
