import { Box, Chip, Container, Paper, Typography } from '@mui/material'
import { useAuth } from '../auth/useAuth'

const COMING_NEXT = [
  'Progress summary, streaks, and solved count',
  'Per-problem status and bookmarks',
  'Your notes, tied to each problem',
  'Submission history with verdicts',
]

/**
 * Minimal authenticated landing pad — the catalog, learning, workspace, and
 * dashboard features land here in Phase 5 units 2-3. Its job in unit 1 is to
 * prove protected routing + session state end to end.
 */
export default function DashboardPage() {
  const { user } = useAuth()

  return (
    <Container maxWidth="md" className="px-4 py-12">
      <Typography variant="h4" component="h1" sx={{ fontWeight: 700 }}>
        Your dashboard
      </Typography>
      <Typography color="text.secondary" className="mt-1">
        Welcome back{nameForGreeting(user?.displayName)} — you are signed in as{' '}
        <strong>{user?.email}</strong>.
      </Typography>

      <Box className="mt-4 flex flex-wrap gap-2">
        {(user?.roles ?? []).map((role) => (
          <Chip key={role} label={role} size="small" color="primary" variant="outlined" />
        ))}
      </Box>

      <Paper variant="outlined" className="mt-8 p-6">
        <Typography variant="h6" component="h2" sx={{ fontWeight: 700 }}>
          What lands here next
        </Typography>
        <Typography color="text.secondary" className="mt-1">
          This dashboard is intentionally minimal in Phase 5 unit 1 — units 2-3 build it out:
        </Typography>
        <Box component="ul" className="mt-3 flex list-disc flex-col gap-1 pl-5">
          {COMING_NEXT.map((item) => (
            <Box component="li" key={item}>
              <Typography color="text.secondary">{item}</Typography>
            </Box>
          ))}
        </Box>
      </Paper>
    </Container>
  )
}

function nameForGreeting(displayName: string | undefined): string {
  return displayName === undefined || displayName.length === 0 ? '' : `, ${displayName}`
}
