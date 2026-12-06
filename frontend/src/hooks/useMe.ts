import { useQuery } from '@tanstack/react-query'
import { queryKeys, useApi } from '@/api/index.ts'

export function useMe() {
  const api = useApi()
  return useQuery({
    queryKey: queryKeys.me,
    queryFn: () => api.getMe(),
    retry: false,
    staleTime: 5 * 60_000,
  })
}
