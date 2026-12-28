import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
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
import { Link as RouterLink, useSearchParams } from 'react-router'
import { ApiError } from '../api/errors'
import { useAuthStore } from '../auth/AuthProvider'

type VerifyState =
  | { kind: 'idle' }
  | { kind: 'verifying' }
  | { kind: 'success' }
  | { kind: 'error'; message: string }

function toVerifyErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return 'That verification token is invalid or has expired. Tokens are single-use and expire after 24 hours.'
    }
    return error.userMessage
  }
  return 'Unexpected error while verifying. Please try again.'
}

/**
 * `/verify-email?token=...` verifies automatically on load (204 -> success
 * state -> link to login). The verification mail carries the bare token, so a
 * manual paste field is offered too — and doubles as the retry path.
 */
export default function VerifyEmailPage() {
  const authStore = useAuthStore()
  const [searchParams] = useSearchParams()
  const tokenFromQuery = searchParams.get('token')

  const [state, setState] = useState<VerifyState>({ kind: 'idle' })
  const [manualToken, setManualToken] = useState('')
  // Single-use token: the auto attempt must fire exactly once, even under
  // StrictMode's double-invoked effects.
  const autoAttempted = useRef(false)

  const verify = useCallback(
    async (token: string) => {
      setState({ kind: 'verifying' })
      try {
        await authStore.verifyEmail(token)
        setState({ kind: 'success' })
      } catch (error) {
        setState({ kind: 'error', message: toVerifyErrorMessage(error) })
      }
    },
    [authStore],
  )

  useEffect(() => {
    if (autoAttempted.current) {
      return
    }
    if (tokenFromQuery === null || tokenFromQuery.length === 0) {
      return
    }
    autoAttempted.current = true
    void verify(tokenFromQuery)
  }, [tokenFromQuery, verify])

  const handleManualSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const token = manualToken.trim()
    if (token.length === 0) {
      return
    }
    void verify(token)
  }

  const showManualForm = state.kind === 'idle' || state.kind === 'error'

  return (
    <Container maxWidth="xs" className="px-4 py-12">
      <Paper variant="outlined" className="p-6 sm:p-8">
        <Typography variant="h4" component="h1" sx={{ fontWeight: 700 }}>
          Verify your email
        </Typography>

        {state.kind === 'success' ? (
          <Box className="mt-4">
            <Alert severity="success">
              <AlertTitle>Email verified</AlertTitle>
              Your email address is confirmed — you can sign in now.
            </Alert>
            <Button
              component={RouterLink}
              to="/login"
              variant="contained"
              size="large"
              className="mt-6"
            >
              Go to log in
            </Button>
          </Box>
        ) : (
          <>
            <Typography color="text.secondary" className="mt-1">
              {tokenFromQuery !== null
                ? 'Verifying the token from your verification link.'
                : 'Paste the token from your verification email.'}
            </Typography>

            {state.kind === 'verifying' && (
              <Box className="mt-4 flex items-center gap-2" role="status">
                <CircularProgress size={20} />
                <Typography>Verifying…</Typography>
              </Box>
            )}

            {state.kind === 'error' && (
              <Alert severity="error" className="mt-4">
                <AlertTitle>Verification failed</AlertTitle>
                {state.message}
              </Alert>
            )}

            {showManualForm && (
              <Box
                component="form"
                onSubmit={handleManualSubmit}
                className="mt-6 flex flex-col gap-4"
              >
                <TextField
                  label="Verification token"
                  value={manualToken}
                  onChange={(event) => setManualToken(event.target.value)}
                  helperText="The 43-character token from the verification email."
                  autoComplete="one-time-code"
                  fullWidth
                />
                <Button
                  type="submit"
                  variant="contained"
                  size="large"
                  disabled={manualToken.trim().length === 0}
                >
                  Verify email
                </Button>
              </Box>
            )}

            {import.meta.env.DEV && (
              <Typography variant="body2" color="text.secondary" className="mt-6">
                Dev note: outgoing mail is captured by MailHog at http://localhost:8025.
              </Typography>
            )}

            <Typography variant="body2" color="text.secondary" className="mt-2">
              Already verified?{' '}
              <Link component={RouterLink} to="/login">
                Log in
              </Link>
            </Typography>
          </>
        )}
      </Paper>
    </Container>
  )
}
