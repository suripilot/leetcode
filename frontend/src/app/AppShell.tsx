import { AppBar, Box, Button, Container, Toolbar, Typography } from '@mui/material'
import { Link as RouterLink, Outlet, useNavigate } from 'react-router'
import { useAuthStore } from '../auth/AuthProvider'
import { useAuth } from '../auth/useAuth'

/**
 * Application shell: MUI app bar with auth-aware navigation + footer,
 * Tailwind utilities for the layout skeleton (D2: MUI for components,
 * Tailwind for layout).
 */
export function AppShell() {
  const { status, user } = useAuth()
  const authStore = useAuthStore()
  const navigate = useNavigate()

  const handleLogout = () => {
    authStore.logout()
    navigate('/login')
  }

  return (
    <Box className="flex min-h-screen flex-col">
      <AppBar position="static">
        <Toolbar className="gap-3">
          <Typography
            component={RouterLink}
            to="/"
            variant="h6"
            className="text-inherit no-underline hover:underline"
            sx={{ fontWeight: 700 }}
          >
            LeetCode 150 Academy
          </Typography>
          <Box className="ml-auto flex items-center gap-2">
            {status === 'authenticated' && user !== null ? (
              <>
                <Typography variant="body2" sx={{ opacity: 0.9 }} className="hidden sm:block">
                  {user.displayName}
                </Typography>
                <Button component={RouterLink} to="/problems" color="inherit">
                  Problems
                </Button>
                <Button component={RouterLink} to="/dashboard" color="inherit">
                  Dashboard
                </Button>
                <Button onClick={handleLogout} color="inherit">
                  Log out
                </Button>
              </>
            ) : (
              <>
                <Button component={RouterLink} to="/login" color="inherit">
                  Log in
                </Button>
                <Button
                  component={RouterLink}
                  to="/register"
                  color="inherit"
                  variant="outlined"
                  sx={{ borderColor: 'rgba(255,255,255,0.6)' }}
                >
                  Sign up
                </Button>
              </>
            )}
          </Box>
        </Toolbar>
      </AppBar>

      <Box component="main" className="flex-1">
        <Outlet />
      </Box>

      <Box component="footer" className="border-t border-gray-200 py-6">
        <Container maxWidth="lg" className="flex flex-col items-center gap-1">
          <Typography variant="body2" color="text.secondary">
            LeetCode 150 Academy — master the 150 most representative problems, one at a time.
          </Typography>
          {import.meta.env.DEV && (
            <Typography variant="caption" color="text.secondary">
              Dev stack: verification mail is captured by MailHog at http://localhost:8025.
            </Typography>
          )}
        </Container>
      </Box>
    </Box>
  )
}
