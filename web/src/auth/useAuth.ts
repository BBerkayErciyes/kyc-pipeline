import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useSyncExternalStore } from 'react'
import { api } from '../api/client'
import { session } from './session'

export function useAuth() {
  const queryClient = useQueryClient()
  const token = useSyncExternalStore(session.subscribe, session.token)
  const me = useQuery({
    queryKey: ['me'],
    queryFn: ({ signal }) => api.me(signal),
    enabled: token !== null,
    staleTime: Infinity,
  })

  return {
    signedIn: token !== null,
    me,
    signIn(newToken: string) {
      // Never show data that was loaded for another user.
      queryClient.clear()
      session.start(newToken)
    },
    signOut() {
      session.end('signed-out')
      queryClient.clear()
    },
  }
}
