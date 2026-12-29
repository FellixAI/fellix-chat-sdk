import type { CodegenTypes, TurboModule } from 'react-native'
import { TurboModuleRegistry } from 'react-native'

export interface Spec extends TurboModule {
  configure(key: string, options: CodegenTypes.UnsafeObject): Promise<void>
  login(userJwt: string): Promise<void>
  logout(): Promise<void>
  setAttributes(attributes: CodegenTypes.UnsafeObject): Promise<void>
  track(name: string): Promise<void>
  setLanguage(language: string | null): Promise<void>
  setAppearance(appearance: string): Promise<void>
  present(destination: CodegenTypes.UnsafeObject): Promise<void>
  dismiss(): Promise<void>
  setLauncherVisible(visible: boolean): Promise<void>
  setLauncherBottomPadding(padding: number): Promise<void>
  unreadCount(): Promise<number>
  setHandlesLinks(handles: boolean): Promise<void>
  setProvidesUserJwt(provides: boolean): Promise<void>
  answerUserJwt(id: string, userJwt: string | null): Promise<void>
  setPushToken(token: string): Promise<void>
  showPush(data: CodegenTypes.UnsafeObject, title: string | null, body: string | null): Promise<boolean>

  readonly onUnreadCountChange: CodegenTypes.EventEmitter<{ count: number }>
  readonly onUserJwtNeeded: CodegenTypes.EventEmitter<{ id: string }>
  readonly onLink: CodegenTypes.EventEmitter<{ url: string }>
}

export default TurboModuleRegistry.getEnforcing<Spec>('FellixChat')
