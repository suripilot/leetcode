import { Box, CircularProgress } from '@mui/material'
import { Navigate, Outlet, useLocation } from 'react-router'
import { useAuth } from '../auth/useAuth'

/**
 * Guards authenticated routes: waits out session hydration, then bounces
 * anonymous visitors to /login carrying the attempted location so the login
 * page can send them back after a successful sign-in.
 */
export function ProtectedRoute() {
  const { status } = useAuth()
  const location = useLocation()

  if (status === 'loading') {
    return (
      <Box
        className="flex min-h-[60vh] items-center justify-center"
        role="status"
        aria-label="Loading session"
      >
        <CircularProgress />
      </Box>
    )
  }

  if (status === 'anonymous') {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />
  }

  return <Outlet />
}
