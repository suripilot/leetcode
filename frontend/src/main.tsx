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
    secondary: { main: '#00897b' },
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
