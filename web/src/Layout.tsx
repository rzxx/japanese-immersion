import type { ReactNode } from 'react'
import { ArrowLeft } from 'lucide-react'
import { Link } from './navigation.tsx'

export const headerLayout = 'flex min-h-16 items-center gap-2 pe-1 ps-4 font-ui md:pe-2'
export const headerTitle = 'min-w-0 text-[22px] leading-tight font-normal max-[360px]:text-lg'
export const contentColumn = 'mx-auto w-full max-w-[620px] px-6 md:px-12'
export const iconButton = 'inline-grid size-12 shrink-0 place-items-center rounded-full text-muted hover:bg-tonal/50 [&>svg]:size-6'
export const tonalIcon = 'inline-grid size-10 shrink-0 place-items-center rounded-full bg-tonal text-ink hover:bg-selection [&>svg]:size-5'
export const textButton = 'inline-flex min-h-10 items-center justify-center gap-2 rounded-full px-3 text-sm font-medium text-accent hover:bg-tonal/50 [&>svg]:size-4'
export const formField = 'min-w-0 flex-[1_1_10rem] rounded-lg border border-outline bg-paper px-3 py-2 text-sm text-ink placeholder:text-muted'

type HeaderProps = { children: ReactNode; actions?: ReactNode; back?: { href: string; label: string } }

export function ScreenHeader({ children, actions, back }: HeaderProps) {
  return <header className={headerLayout}>
    {back && <Link href={back.href} className={`${iconButton} -ms-3 text-ink`} aria-label={back.label} title={back.label}>
      <ArrowLeft />
    </Link>}
    {children}
    {actions}
  </header>
}
