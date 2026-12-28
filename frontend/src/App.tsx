import { Suspense, lazy, useEffect } from 'react'
import { Box, CircularProgress, Link, Typography } from '@mui/material'
import { Route, Routes, Link as RouterLink } from 'react-router'
import { AppShell } from './app/AppShell'
import { ErrorBoundary } from './app/ErrorBoundary'
import { ProtectedRoute } from './app/ProtectedRoute'
import { authStore } from './auth/authStore'

// Code-split routes (umbrella § performance sanity): nothing but the landing
// path ships eagerly; Monaco arrives with the workspace route in unit 3.
const LandingPage = lazy(() => import('./pages/LandingPage'))
const LoginPage = lazy(() => import('./pages/LoginPage'))
const RegisterPage = lazy(() => import('./pages/RegisterPage'))
const VerifyEmailPage = lazy(() => import('./pages/VerifyEmailPage'))
const DashboardPage = lazy(() => import('./pages/DashboardPage'))
const ProblemsPage = lazy(() => import('./pages/ProblemsPage'))
const LearnProblemPage = lazy(() => import('./pages/LearnProblemPage'))

function RouteFallback() {
  return (
    <Box
      className="flex min-h-[60vh] items-center justify-center"
      role="status"
      aria-label="Loading page"
    >
      <CircularProgress />
    </Box>
  )
}

function NotFoundPage() {
  return (
    <Box className="mx-auto flex max-w-xl flex-col items-center gap-3 px-4 py-16 text-center">
      <Typography variant="h4" component="h1">
        Page not found
      </Typography>
      <Typography color="text.secondary">
        The page you are looking for does not exist.{' '}
        <Link component={RouterLink} to="/">
          Back to the landing page
        </Link>
        .
      </Typography>
    </Box>
  )
}

export default function App() {
  useEffect(() => {
    void authStore.hydrate()
  }, [])

  return (
    <ErrorBoundary>
      <Suspense fallback={<RouteFallback />}>
        <Routes>
          <Route element={<AppShell />}>
            <Route index element={<LandingPage />} />
            <Route path="login" element={<LoginPage />} />
            <Route path="register" element={<RegisterPage />} />
            <Route path="verify-email" element={<VerifyEmailPage />} />
            <Route element={<ProtectedRoute />}>
              <Route path="dashboard" element={<DashboardPage />} />
              <Route path="problems" element={<ProblemsPage />} />
              <Route path="learn/:slug" element={<LearnProblemPage />} />
            </Route>
            <Route path="*" element={<NotFoundPage />} />
          </Route>
        </Routes>
      </Suspense>
    </ErrorBoundary>
  )
}
