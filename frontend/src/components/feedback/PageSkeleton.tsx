import type { ReactNode } from 'react'
import { Skeleton } from '@/components/ui/skeleton.tsx'

function Loading({ children, label }: { children: ReactNode; label: string }) {
  return (
    <div role="status" aria-live="polite" aria-busy="true">
      <span className="sr-only">{label}</span>
      {children}
    </div>
  )
}

/** Squelette plein écran (vérification de session). */
export function PageSkeleton() {
  return (
    <Loading label="Chargement d’Evalio…">
      <div className="flex min-h-svh bg-surface" aria-hidden="true">
        <div className="hidden w-56 shrink-0 bg-canvas p-6 lg:block">
          <Skeleton className="h-8 w-24" />
          <Skeleton className="mt-8 h-11 w-full" />
          <Skeleton className="mt-2 h-11 w-full" />
          <Skeleton className="mt-2 h-11 w-full" />
        </div>
        <div className="flex-1 p-4 sm:p-8">
          <Skeleton className="h-8 w-64 max-w-full" />
          <Skeleton className="mt-2 h-4 w-80 max-w-full" />
          <Skeleton className="mt-6 h-36 w-full" />
        </div>
      </div>
    </Loading>
  )
}

/** Squelette du tableau de bord : bandeau, 6 cartes d'UE, deux cartes. */
export function DashboardSkeleton() {
  return (
    <Loading label="Chargement du tableau de bord…">
      <div className="flex flex-col gap-5 px-4 py-6 sm:px-8 sm:py-8" aria-hidden="true">
        <Skeleton className="h-10 w-64 max-w-full" />
        <Skeleton className="h-4 w-80 max-w-full" />
        <Skeleton className="h-36 w-full" />
        <div className="grid grid-cols-1 gap-4 min-[420px]:grid-cols-2 md:grid-cols-3 xl:grid-cols-6">
          {Array.from({ length: 6 }, (_, index) => (
            <Skeleton key={index} className="h-[216px]" />
          ))}
        </div>
        <div className="flex flex-col gap-6 xl:flex-row">
          <Skeleton className="h-72 w-full xl:w-[648px]" />
          <Skeleton className="h-72 flex-1" />
        </div>
      </div>
    </Loading>
  )
}

/** Squelette d'un écran de détail ou de liste : fil d'Ariane, titre, bandeau, tableau. */
export function ContentSkeleton({ label = 'Chargement…' }: { label?: string }) {
  return (
    <Loading label={label}>
      <div className="flex flex-col gap-5 px-4 py-6 sm:px-8 sm:py-8" aria-hidden="true">
        <Skeleton className="h-4 w-32" />
        <Skeleton className="h-10 w-96 max-w-full" />
        <Skeleton className="h-4 w-72 max-w-full" />
        <Skeleton className="h-32 w-full" />
        <Skeleton className="h-16 w-full" />
        <Skeleton className="h-16 w-full" />
        <Skeleton className="h-16 w-full" />
      </div>
    </Loading>
  )
}
