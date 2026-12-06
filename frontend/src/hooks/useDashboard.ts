import { useQuery } from '@tanstack/react-query'
import { queryKeys, useApi } from '@/api/index.ts'

export function useDashboard(semesterId: string) {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.dashboard(semesterId),
    queryFn: () => api.getDashboard(semesterId),
    enabled: Boolean(semesterId),
  })
}
