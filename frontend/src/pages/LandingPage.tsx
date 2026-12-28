import { Box, Button, Chip, Container, Grid, Paper, Typography } from '@mui/material'
import { Link as RouterLink } from 'react-router'
import { useAuth } from '../auth/useAuth'

const FEATURES = [
  {
    title: 'Guided lessons',
    body: 'Every problem walks you through the statement, hints, approaches, and complexity trade-offs — in six learning modes from guided to challenge.',
  },
  {
    title: 'Step-by-step visualizations',
    body: 'Algorithms animate step by step on the actual data structures, so you see why the optimal solution works instead of memorizing it.',
  },
  {
    title: 'Built-in workspace',
    body: 'Write Java directly in the browser, dry-run against the visible tests, submit for full judging, and track your streak as you go.',
  },
]

const STATS = [
  '150 curated problems',
  '23 categories',
  'Easy / Medium / Hard',
  'Run + submit judging',
]

export default function LandingPage() {
  const { status } = useAuth()
  const isAuthenticated = status === 'authenticated'

  return (
    <Box>
      <Box className="border-b border-gray-200 bg-gray-50">
        <Container maxWidth="lg" className="px-4 py-16 text-center sm:py-24">
          <Typography variant="overline" color="text.secondary">
            Learn - Visualize - Code - Submit
          </Typography>
          <Typography
            variant="h1"
            component="h1"
            className="mx-auto mt-2 max-w-3xl"
            sx={{ fontWeight: 800, fontSize: { xs: '2.25rem', md: '3.25rem' }, lineHeight: 1.15 }}
          >
            Master the 150 most representative LeetCode problems
          </Typography>
          <Typography
            variant="h5"
            color="text.secondary"
            className="mx-auto mt-4 max-w-2xl"
            sx={{ fontWeight: 400 }}
          >
            Guided lessons, step-by-step visualizations, and a built-in Java workspace — everything
            you need to go from first read to accepted submission.
          </Typography>
          <Box className="mt-8 flex flex-wrap items-center justify-center gap-3">
            {isAuthenticated ? (
              <Button component={RouterLink} to="/dashboard" variant="contained" size="large">
                Go to dashboard
              </Button>
            ) : (
              <>
                <Button component={RouterLink} to="/register" variant="contained" size="large">
                  Create free account
                </Button>
                <Button component={RouterLink} to="/login" variant="outlined" size="large">
                  Log in
                </Button>
              </>
            )}
          </Box>
        </Container>
      </Box>

      <Container maxWidth="lg" className="px-4 py-14">
        <Grid container spacing={4}>
          {FEATURES.map((feature) => (
            <Grid key={feature.title} size={{ xs: 12, md: 4 }}>
              <Paper variant="outlined" className="h-full p-6">
                <Typography variant="h5" component="h2" sx={{ fontWeight: 700 }}>
                  {feature.title}
                </Typography>
                <Typography color="text.secondary" className="mt-2">
                  {feature.body}
                </Typography>
              </Paper>
            </Grid>
          ))}
        </Grid>
      </Container>

      <Box className="border-t border-gray-200">
        <Container
          maxWidth="lg"
          className="flex flex-wrap items-center justify-center gap-3 px-4 py-8"
        >
          {STATS.map((stat) => (
            <Chip key={stat} label={stat} variant="outlined" />
          ))}
        </Container>
      </Box>
    </Box>
  )
}
