import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { CssBaseline, ThemeProvider, createTheme } from '@mui/material'
import { BrowserRouter } from 'react-router'
import App from './App'
import { setSessionExpiredHandler } from './api/client'
import { AuthProvider } from './auth/AuthProvider'
import { authStore } from './auth/authStore'
import './index.css'

// A failed refresh attempt (rotated/revoked/expired refresh token) means the
// session is gone: the API client clears the tokens, this handler flips the
// store to anonymous, and ProtectedRoute redirects to /login (decision D4).
setSessionExpiredHandler(() => {
  authStore.handleSessionExpired()
})

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      refetchOnWindowFocus: false,
      staleTime: 30_000,
    },
  },
})

const theme = createTheme({
  palette: {
    primary: { main: '#1565c0' },
    // #00897b (MUI's default secondary) only reaches ~4.3:1 as outlined
    // chip/button text on white — below WCAG AA 4.5:1 (axe
    // color-contrast). #00695c reaches ~6.6:1.
    secondary: { main: '#00695c' },
    // MUI's default warning.contrastText is '#fff', which only reaches
    // ~3.1:1 against warning.main (#ed6c02) — below the WCAG AA 4.5:1
    // requirement (axe color-contrast, e.g. the Medium difficulty chips on
    // the roadmap). Black text reaches ~6.7:1 on that background.
    warning: { main: '#ed6c02', contrastText: '#000' },
  },
  shape: { borderRadius: 10 },
})

const rootElement = document.getElementById('root')
if (rootElement === null) {
  throw new Error('Root element #root not found in index.html')
}

createRoot(rootElement).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        <AuthProvider store={authStore}>
          <BrowserRouter>
            <App />
          </BrowserRouter>
        </AuthProvider>
      </ThemeProvider>
    </QueryClientProvider>
  </StrictMode>,
)
