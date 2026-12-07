import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { queryKeys, type UserSettings } from '@evalio/shared'
import { useApi } from '@/services/services'

export function useMe() {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.me,
    queryFn: () => api.getMe(),
    retry: false,
    staleTime: 5 * 60_000,
  })
}

export function useSemesters(enabled = true) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.semesters,
    queryFn: () => api.getSemesters(),
    staleTime: 5 * 60_000,
    enabled,
  })
}

export function useDashboard(semesterId: string) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.dashboard(semesterId),
    queryFn: () => api.getDashboard(semesterId),
    enabled: Boolean(semesterId),
  })
}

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

export function useSettings(enabled = true) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.settings,
    queryFn: () => api.getSettings(),
    enabled,
  })
}

export function useUpdateSettings() {
  const api = useApi()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (patch: Partial<UserSettings>) => api.updateSettings(patch),
    onSuccess: (data) => queryClient.setQueryData(queryKeys.settings, data),
  })
}
