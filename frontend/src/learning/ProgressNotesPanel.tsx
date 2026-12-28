import { useState, type FormEvent } from 'react'
import { Alert, Box, Button, Chip, Paper, Skeleton, TextField, Typography } from '@mui/material'
import { ApiError } from '../api/errors'
import { NOTE_MAX_LENGTH } from '../api/progress'
import {
  useBookmarkMutation,
  useCreateNoteMutation,
  useDeleteNoteMutation,
  useNotes,
  useProblemProgress,
  useUpdateNoteMutation,
} from '../api/queries'
import { formatTimestamp } from '../app/time'
import type { Note, ProblemStatus } from '../api/types'

/**
 * Progress + notes panel for the learning page (P5-u3b deliverable 1):
 * status badge (Never attempted / ATTEMPTED / SOLVED), attempts + accepted
 * counts + solved/last-submitted timestamps, the bookmark toggle, and full
 * notes CRUD (add with a live x/4000 counter, edit in place by `noteId`,
 * delete). Content-independent by design: it renders for ALL problems,
 * `content: null` included (S2 — progress is per-problem user state).
 *
 * House style: the forms are `noValidate` with mirrored JS validation —
 * an empty or >4000-char body is rejected client-side before any call.
 * A 404 from update/delete means a foreign/unknown noteId: the mutation
 * hooks refresh the notes list, and the panel says so gracefully.
 */

/** Client-side mirror of the server's 1-4000 bound on a note body. */
export function noteBodyError(body: string): string | undefined {
  if (body.length === 0) {
    return 'A note cannot be empty.'
  }
  if (body.length > NOTE_MAX_LENGTH) {
    return `A note must be at most ${String(NOTE_MAX_LENGTH)} characters.`
  }
  return undefined
}

function requestErrorText(error: unknown): string {
  if (error instanceof ApiError) {
    return error.userMessage
  }
  return 'The request could not be completed. Please try again.'
}

function noteErrorText(error: unknown): string {
  if (error instanceof ApiError && error.status === 404) {
    return 'That note no longer exists — the list has been refreshed.'
  }
  return requestErrorText(error)
}

function StatusChip({ status }: { status: ProblemStatus | null }) {
  if (status === 'SOLVED') {
    return <Chip label="Solved" color="success" size="small" />
  }
  if (status === 'ATTEMPTED') {
    return <Chip label="Attempted" color="warning" size="small" />
  }
  return <Chip label="Never attempted" variant="outlined" size="small" />
}

export function ProgressNotesPanel({ problemId }: { problemId: string }) {
  const progress = useProblemProgress(problemId)
  const notes = useNotes(problemId)

  const bookmarked = progress.data?.bookmarked ?? false
  const bookmark = useBookmarkMutation(problemId, bookmarked)
  const createNoteMutation = useCreateNoteMutation(problemId)
  const updateNoteMutation = useUpdateNoteMutation(problemId)
  const deleteNoteMutation = useDeleteNoteMutation(problemId)

  const [draft, setDraft] = useState('')
  const [draftError, setDraftError] = useState<string | undefined>(undefined)
  const [editingNoteId, setEditingNoteId] = useState<string | null>(null)
  const [editDraft, setEditDraft] = useState('')
  const [editError, setEditError] = useState<string | undefined>(undefined)

  const handleAddNote = (event: FormEvent): void => {
    event.preventDefault()
    const error = noteBodyError(draft)
    setDraftError(error)
    if (error !== undefined) {
      return
    }
    createNoteMutation.mutate(draft, {
      onSuccess: () => {
        setDraft('')
        setDraftError(undefined)
      },
    })
  }

  const startEdit = (note: Note): void => {
    setEditingNoteId(note.noteId)
    setEditDraft(note.body)
    setEditError(undefined)
  }

  const cancelEdit = (): void => {
    setEditingNoteId(null)
    setEditDraft('')
    setEditError(undefined)
  }

  const handleSaveEdit = (event: FormEvent): void => {
    event.preventDefault()
    if (editingNoteId === null) {
      return
    }
    const error = noteBodyError(editDraft)
    setEditError(error)
    if (error !== undefined) {
      return
    }
    updateNoteMutation.mutate(
      { noteId: editingNoteId, body: editDraft },
      {
        onSuccess: () => cancelEdit(),
      },
    )
  }

  return (
    <Paper variant="outlined" className="flex flex-col gap-5 p-4" aria-label="Progress and notes">
      {/* --- Status + bookmark ------------------------------------------------ */}
      <Box component="section" className="flex flex-col gap-2" aria-label="Progress status">
        <Typography variant="h6" component="h3" sx={{ fontWeight: 700 }}>
          Your progress
        </Typography>
        {progress.isPending ? (
          <Skeleton aria-label="Loading progress" />
        ) : progress.isError ? (
          <Alert severity="error" aria-label="Progress failed to load">
            {requestErrorText(progress.error)}
          </Alert>
        ) : progress.data !== undefined ? (
          <>
            <Box className="flex flex-wrap items-center gap-2">
              <StatusChip status={progress.data.status} />
              <Button
                size="small"
                variant={progress.data.bookmarked ? 'contained' : 'outlined'}
                aria-pressed={progress.data.bookmarked}
                disabled={bookmark.isPending}
                onClick={() => bookmark.mutate()}
              >
                {progress.data.bookmarked ? 'Bookmarked' : 'Bookmark'}
              </Button>
            </Box>
            <Typography variant="body2" color="text.secondary">
              {`Attempts: ${String(progress.data.attempts)} · Accepted submissions: ${String(progress.data.acceptedCount)}`}
            </Typography>
            <Typography variant="body2" color="text.secondary">
              {`Solved: ${formatTimestamp(progress.data.solvedAt)} · Last submitted: ${formatTimestamp(progress.data.lastSubmittedAt)}`}
            </Typography>
            {bookmark.isError && (
              <Alert severity="error" aria-label="Bookmark update failed">
                {requestErrorText(bookmark.error)}
              </Alert>
            )}
          </>
        ) : null}
      </Box>

      {/* --- Notes CRUD -------------------------------------------------------- */}
      <Box component="section" className="flex flex-col gap-3" aria-label="Notes">
        <Typography variant="h6" component="h3" sx={{ fontWeight: 700 }}>
          Notes
        </Typography>
        {notes.isPending ? (
          <Skeleton aria-label="Loading notes" />
        ) : notes.isError ? (
          <Alert severity="error" aria-label="Notes failed to load">
            {requestErrorText(notes.error)}
          </Alert>
        ) : (notes.data?.length ?? 0) === 0 ? (
          <Typography variant="body2" color="text.secondary">
            No notes yet.
          </Typography>
        ) : (
          <Box component="ul" className="m-0 flex list-none flex-col gap-3 p-0">
            {notes.data?.map((note) => {
              const isEditing = editingNoteId === note.noteId
              return (
                <Box component="li" key={note.noteId} className="flex flex-col gap-2">
                  {isEditing ? (
                    <Box
                      component="form"
                      noValidate
                      onSubmit={handleSaveEdit}
                      className="flex flex-col gap-2"
                    >
                      <TextField
                        label="Edit note"
                        multiline
                        minRows={3}
                        value={editDraft}
                        onChange={(event) => {
                          setEditDraft(event.target.value)
                          if (editError !== undefined) {
                            setEditError(undefined)
                          }
                        }}
                        error={editError !== undefined}
                        helperText={
                          editError ?? `${String(editDraft.length)}/${String(NOTE_MAX_LENGTH)}`
                        }
                        inputProps={{ 'aria-label': 'Edited note body' }}
                      />
                      <Box className="flex gap-2">
                        <Button
                          type="submit"
                          size="small"
                          variant="contained"
                          disabled={updateNoteMutation.isPending}
                        >
                          Save note
                        </Button>
                        <Button size="small" onClick={cancelEdit}>
                          Cancel edit
                        </Button>
                      </Box>
                    </Box>
                  ) : (
                    <>
                      <Typography variant="body2" className="whitespace-pre-wrap">
                        {note.body}
                      </Typography>
                      <Typography variant="caption" color="text.secondary">
                        {`Created ${formatTimestamp(note.createdAt)} · Updated ${formatTimestamp(note.updatedAt)}`}
                      </Typography>
                      <Box className="flex gap-2">
                        <Button size="small" onClick={() => startEdit(note)}>
                          Edit note
                        </Button>
                        <Button
                          size="small"
                          color="error"
                          disabled={deleteNoteMutation.isPending}
                          onClick={() => deleteNoteMutation.mutate(note.noteId)}
                        >
                          Delete note
                        </Button>
                      </Box>
                    </>
                  )}
                </Box>
              )
            })}
          </Box>
        )}
        {(updateNoteMutation.isError || deleteNoteMutation.isError) && (
          <Alert severity="error" aria-label="Note update failed">
            {noteErrorText(updateNoteMutation.error ?? deleteNoteMutation.error)}
          </Alert>
        )}

        <Box component="form" noValidate onSubmit={handleAddNote} className="flex flex-col gap-2">
          <TextField
            label="Add a note"
            multiline
            minRows={3}
            value={draft}
            onChange={(event) => {
              setDraft(event.target.value)
              if (draftError !== undefined) {
                setDraftError(undefined)
              }
            }}
            error={draftError !== undefined}
            helperText={draftError ?? `${String(draft.length)}/${String(NOTE_MAX_LENGTH)}`}
            inputProps={{ 'aria-label': 'New note body' }}
          />
          <Box>
            <Button type="submit" variant="contained" disabled={createNoteMutation.isPending}>
              Add note
            </Button>
          </Box>
          {createNoteMutation.isError && (
            <Alert severity="error" aria-label="Adding the note failed">
              {noteErrorText(createNoteMutation.error)}
            </Alert>
          )}
        </Box>
      </Box>
    </Paper>
  )
}
