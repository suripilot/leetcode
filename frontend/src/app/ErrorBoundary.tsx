import { Component, type ErrorInfo, type ReactNode } from 'react'
import { Alert, Box, Button } from '@mui/material'

interface ErrorBoundaryProps {
  children: ReactNode
}

interface ErrorBoundaryState {
  error: Error | null
}

/**
 * Route-level error boundary for the query/render tree: failures surface as
 * a readable alert with a retry action instead of a blank screen (umbrella §
 * requirements: structured error surfacing, never raw dumps).
 */
export class ErrorBoundary extends Component<ErrorBoundaryProps, ErrorBoundaryState> {
  state: ErrorBoundaryState = { error: null }

  static getDerivedStateFromError(error: Error): ErrorBoundaryState {
    return { error }
  }

  componentDidCatch(error: Error, errorInfo: ErrorInfo): void {
    console.error('Unhandled UI error', {
      message: error.message,
      componentStack: errorInfo.componentStack,
    })
  }

  private handleReset = (): void => {
    this.setState({ error: null })
  }

  render(): ReactNode {
    const { error } = this.state
    if (error === null) {
      return this.props.children
    }
    return (
      <Box className="mx-auto max-w-xl px-4 py-10">
        <Alert
          severity="error"
          action={
            <Button color="inherit" size="small" onClick={this.handleReset}>
              Try again
            </Button>
          }
        >
          Something went wrong loading this page. {error.message}
        </Alert>
      </Box>
    )
  }
}
