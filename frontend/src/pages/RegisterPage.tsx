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
import { Link as RouterLink } from 'react-router'
import { ApiError } from '../api/errors'
import { useAuthStore } from '../auth/AuthProvider'

/**
 * Client validation mirrors the server's RegisterRequest constraints exactly
 * (decisions D5 + umbrella § API shapes): email <= 320 + @Email,
 * displayName 1-120, password 10-128.
 */
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const EMAIL_MAX_LENGTH = 320
const DISPLAY_NAME_MIN = 1
const DISPLAY_NAME_MAX = 120
const PASSWORD_MIN = 10
const PASSWORD_MAX = 128

interface FieldErrors {
  email?: string
  displayName?: string
  password?: string
}

function validateRegister(values: {
  email: string
  displayName: string
  password: string
}): FieldErrors {
  const errors: FieldErrors = {}
  const email = values.email.trim()
  if (email.length === 0) {
    errors.email = 'Email is required.'
  } else if (email.length > EMAIL_MAX_LENGTH) {
    errors.email = `Email must be at most ${EMAIL_MAX_LENGTH} characters.`
  } else if (!EMAIL_PATTERN.test(email)) {
    errors.email = 'Enter a valid email address.'
  }

  const displayName = values.displayName.trim()
  if (displayName.length === 0) {
    errors.displayName = 'Display name is required.'
  } else if (displayName.length < DISPLAY_NAME_MIN || displayName.length > DISPLAY_NAME_MAX) {
    errors.displayName = `Display name must be between ${DISPLAY_NAME_MIN} and ${DISPLAY_NAME_MAX} characters.`
  }

  if (values.password.length < PASSWORD_MIN || values.password.length > PASSWORD_MAX) {
    errors.password = `Password must be between ${PASSWORD_MIN} and ${PASSWORD_MAX} characters.`
  }
  return errors
}

export default function RegisterPage() {
  const authStore = useAuthStore()

  const [email, setEmail] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [submitError, setSubmitError] = useState<ApiError | null>(null)
  const [emailTaken, setEmailTaken] = useState(false)
  const [registeredEmail, setRegisteredEmail] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const values = { email, displayName, password }
    const validation = validateRegister(values)
    setFieldErrors(validation)
    setSubmitError(null)
    setEmailTaken(false)
    if (
      validation.email !== undefined ||
      validation.displayName !== undefined ||
      validation.password !== undefined
    ) {
      return
    }
    setSubmitting(true)
    try {
      const response = await authStore.register({
        email: values.email.trim(),
        displayName: values.displayName.trim(),
        password: values.password,
      })
      setRegisteredEmail(response.email)
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        setEmailTaken(true)
      } else if (error instanceof ApiError) {
        setSubmitError(error)
      } else {
        setSubmitError(
          new ApiError({
            status: 0,
            fallback: 'Unexpected error while creating the account. Please try again.',
          }),
        )
      }
    } finally {
      setSubmitting(false)
    }
  }

  if (registeredEmail !== null) {
    return (
      <Container maxWidth="xs" className="px-4 py-12">
        <Paper variant="outlined" className="p-6 sm:p-8">
          <Alert severity="success">
            <AlertTitle>Check your email</AlertTitle>
            We sent a verification token to <strong>{registeredEmail}</strong>. The token is
            single-use and expires after 24 hours.
          </Alert>
          {import.meta.env.DEV && (
            <Typography variant="body2" color="text.secondary" className="mt-4">
              Dev note: this stack captures outgoing mail with MailHog — open http://localhost:8025,
              find the message, and copy the 43-character token from the body.
            </Typography>
          )}
          <Box className="mt-6 flex flex-col gap-3">
            <Button component={RouterLink} to="/verify-email" variant="contained">
              I have the token — verify now
            </Button>
            <Button component={RouterLink} to="/login" variant="text">
              Back to log in
            </Button>
          </Box>
        </Paper>
      </Container>
    )
  }

  return (
    <Container maxWidth="xs" className="px-4 py-12">
      <Paper variant="outlined" className="p-6 sm:p-8">
        <Typography variant="h4" component="h1" sx={{ fontWeight: 700 }}>
          Create your account
        </Typography>
        <Typography color="text.secondary" className="mt-1">
          Free account: 150 problems, visualizations, and the full workspace.
        </Typography>

        <Box
          component="form"
          onSubmit={handleSubmit}
          noValidate
          className="mt-6 flex flex-col gap-4"
        >
          {emailTaken && (
            <Alert severity="warning">
              <AlertTitle>Email already registered</AlertTitle>
              That email is already taken.{' '}
              <Link component={RouterLink} to="/login">
                Try signing in instead.
              </Link>
            </Alert>
          )}
          {submitError !== null && (
            <Alert severity="error">
              <AlertTitle>Registration failed</AlertTitle>
              {submitError.userMessage}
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
            label="Display name"
            value={displayName}
            onChange={(event) => setDisplayName(event.target.value)}
            error={fieldErrors.displayName !== undefined}
            helperText={fieldErrors.displayName}
            autoComplete="nickname"
            fullWidth
          />
          <TextField
            label="Password"
            type="password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            error={fieldErrors.password !== undefined}
            helperText={
              fieldErrors.password ?? `Between ${PASSWORD_MIN} and ${PASSWORD_MAX} characters.`
            }
            autoComplete="new-password"
            fullWidth
          />
          <Button
            type="submit"
            variant="contained"
            size="large"
            disabled={submitting}
            startIcon={submitting ? <CircularProgress size={18} color="inherit" /> : undefined}
          >
            {submitting ? 'Creating account…' : 'Create account'}
          </Button>
        </Box>

        <Typography variant="body2" color="text.secondary" className="mt-6">
          Already registered?{' '}
          <Link component={RouterLink} to="/login">
            Log in
          </Link>
        </Typography>
      </Paper>
    </Container>
  )
}
