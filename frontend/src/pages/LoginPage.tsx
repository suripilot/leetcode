import { useState, type FormEvent } from 'react'
import {
  Alert,
  AlertTitle,
  Box,
  Button,
  CircularProgress,
  Container,
  Link,
  Paper,
  TextField,
  Typography,
} from '@mui/material'
import { Link as RouterLink, useLocation, useNavigate } from 'react-router'
import { ApiError } from '../api/errors'
import { useAuthStore } from '../auth/AuthProvider'

/** Practical email shape check mirroring the server's @Email constraint. */
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const EMAIL_MAX_LENGTH = 320

interface LoginFailure {
  severity: 'error' | 'warning'
  title: string
  message: string
  showVerifyCta: boolean
}

/** D5: 401 (bad credentials), 403 (email not verified), 423 (locked) are distinct. */
function mapLoginFailure(error: unknown): LoginFailure {
  if (error instanceof ApiError) {
    switch (error.status) {
      case 401:
        return {
          severity: 'error',
          title: 'Invalid credentials',
          message: 'Invalid email or password. Please check your credentials and try again.',
          showVerifyCta: false,
        }
      case 403:
        return {
          severity: 'warning',
          title: 'Email not verified',
          message:
            'Your email address is not verified yet, so sign-in is blocked. Find the verification token in your inbox and verify first.',
          showVerifyCta: true,
        }
      case 423:
        return {
          severity: 'error',
          title: 'Account locked',
          message:
            'Too many failed sign-in attempts. The account is locked for 15 minutes — please try again later.',
          showVerifyCta: false,
        }
      default:
        return {
          severity: 'error',
          title: 'Sign-in failed',
          message: error.userMessage,
          showVerifyCta: false,
        }
    }
  }
  return {
    severity: 'error',
    title: 'Sign-in failed',
    message: 'Unexpected error while signing in. Please try again.',
    showVerifyCta: false,
  }
}

function validateLogin(email: string, password: string): { email?: string; password?: string } {
  const errors: { email?: string; password?: string } = {}
  const trimmedEmail = email.trim()
  if (trimmedEmail.length === 0) {
    errors.email = 'Email is required.'
  } else if (trimmedEmail.length > EMAIL_MAX_LENGTH) {
    errors.email = `Email must be at most ${EMAIL_MAX_LENGTH} characters.`
  } else if (!EMAIL_PATTERN.test(trimmedEmail)) {
    errors.email = 'Enter a valid email address.'
  }
  if (password.length === 0) {
    errors.password = 'Password is required.'
  }
  return errors
}

export default function LoginPage() {
  const authStore = useAuthStore()
  const navigate = useNavigate()
  const location = useLocation()

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState<{ email?: string; password?: string }>({})
  const [failure, setFailure] = useState<LoginFailure | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const fromState = location.state as { from?: string } | null
  const from = fromState?.from ?? '/dashboard'

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const validation = validateLogin(email, password)
    setFieldErrors(validation)
    setFailure(null)
    if (validation.email !== undefined || validation.password !== undefined) {
      return
    }
    setSubmitting(true)
    try {
      await authStore.login({ email: email.trim(), password })
      navigate(from, { replace: true })
    } catch (error) {
      setFailure(mapLoginFailure(error))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Container maxWidth="xs" className="px-4 py-12">
      <Paper variant="outlined" className="p-6 sm:p-8">
        <Typography variant="h4" component="h1" sx={{ fontWeight: 700 }}>
          Log in
        </Typography>
        <Typography color="text.secondary" className="mt-1">
          Welcome back — sign in to continue your streak.
        </Typography>

        <Box
          component="form"
          onSubmit={handleSubmit}
          noValidate
          className="mt-6 flex flex-col gap-4"
        >
          {failure !== null && (
            <Alert
              severity={failure.severity}
              action={
                failure.showVerifyCta ? (
                  <Button component={RouterLink} to="/verify-email" color="inherit" size="small">
                    Verify email
                  </Button>
                ) : undefined
              }
            >
              <AlertTitle>{failure.title}</AlertTitle>
              {failure.message}
              {failure.showVerifyCta && import.meta.env.DEV && (
                <> Dev note: the token lands in MailHog at http://localhost:8025.</>
              )}
            </Alert>
          )}

          <TextField
            label="Email"
            type="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            error={fieldErrors.email !== undefined}
            helperText={fieldErrors.email}
            autoComplete="email"
            autoFocus
            fullWidth
          />
          <TextField
            label="Password"
            type="password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            error={fieldErrors.password !== undefined}
            helperText={fieldErrors.password}
            autoComplete="current-password"
            fullWidth
          />
          <Button
            type="submit"
            variant="contained"
            size="large"
            disabled={submitting}
            startIcon={submitting ? <CircularProgress size={18} color="inherit" /> : undefined}
          >
            {submitting ? 'Signing in…' : 'Sign in'}
          </Button>
        </Box>

        <Typography variant="body2" color="text.secondary" className="mt-6">
          No account yet?{' '}
          <Link component={RouterLink} to="/register">
            Create one — it takes a minute.
          </Link>
        </Typography>
      </Paper>
    </Container>
  )
}
