import { useQuery } from '@tanstack/react-query'
import { queryKeys, useApi } from '@/api/index.ts'

export function useUes(semesterId: string) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.ues(semesterId),
    queryFn: () => api.getUes(semesterId),
    enabled: Boolean(semesterId),
  })
}

export function useUe(ueId: string | undefined) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.ue(ueId ?? ''),
    queryFn: () => api.getUe(ueId ?? ''),
    enabled: Boolean(ueId),
  })
}

export function useModules(semesterId: string) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.modules(semesterId),
    queryFn: () => api.getModules(semesterId),
    enabled: Boolean(semesterId),
  })
}

export function useModule(moduleId: string | undefined) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.module(moduleId ?? ''),
    queryFn: () => api.getModule(moduleId ?? ''),
    enabled: Boolean(moduleId),
  })
}

export function useSearch(query: string, semesterId: string) {
  const api = useApi()
  const term = query.trim()
  return useQuery({
    queryKey: queryKeys.search(semesterId, term),
    queryFn: () => api.search(term, semesterId),
    enabled: term.length >= 2 && Boolean(semesterId),
    staleTime: 60_000,
  })
}
