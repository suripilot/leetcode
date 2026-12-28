import * as monaco from 'monaco-editor'
import editorWorker from 'monaco-editor/esm/vs/editor/editor.worker?worker'
import { useEffect, useRef } from 'react'

/**
 * The Monaco wrapper (S3 — local bundling, ZERO CDN references). The editor
 * instance comes straight from the npm `monaco-editor` package and the web
 * worker from a Vite `?worker` import — there is no loader/CDN layer at all,
 * so no CDN string can leak into the built chunk (AC4). This module is
 * reached ONLY through a dynamic import (WorkspaceSection's React.lazy), so
 * monaco-editor lands in its OWN async chunk — never in the LearnProblemPage
 * initial chunk.
 */

// Java judging needs only the base editor worker (no language services).
self.MonacoEnvironment = {
  getWorker(): Worker {
    return new editorWorker()
  },
}

// vs-dark's comment green (#608b4e) only reaches ~4.2:1 on the editor
// background (#1e1e1e) — below WCAG AA 4.5:1 (axe color-contrast). A
// lighter green (#6a9c58, ~5.2:1) keeps the hue and passes.
monaco.editor.defineTheme('leetcode150-dark', {
  base: 'vs-dark',
  inherit: true,
  rules: [{ token: 'comment', foreground: '6a9c58' }],
  colors: {},
})

export interface MonacoEditorProps {
  value: string
  onChange: (value: string) => void
}

export default function MonacoEditor({ value, onChange }: MonacoEditorProps) {
  const containerRef = useRef<HTMLDivElement | null>(null)
  const editorRef = useRef<monaco.editor.IStandaloneCodeEditor | null>(null)
  const onChangeRef = useRef(onChange)
  onChangeRef.current = onChange
  const initialValue = useRef(value)

  useEffect(() => {
    const container = containerRef.current
    if (!container) {
      return undefined
    }
    const editor = monaco.editor.create(container, {
      value: initialValue.current,
      language: 'java',
      theme: 'leetcode150-dark',
      minimap: { enabled: false },
      fontSize: 14,
      scrollBeyondLastLine: false,
      automaticLayout: true,
    })
    editorRef.current = editor
    const changeSubscription = editor.onDidChangeModelContent(() => {
      onChangeRef.current(editor.getValue())
    })
    return () => {
      changeSubscription.dispose()
      editor.dispose()
      editorRef.current = null
    }
  }, [])

  // External value changes (draft restore, reset-to-starter) flow in here;
  // the guard keeps user keystrokes from looping back through setValue.
  useEffect(() => {
    const editor = editorRef.current
    if (editor !== null && editor.getValue() !== value) {
      editor.setValue(value)
    }
  }, [value])

  return <div ref={containerRef} style={{ height: 360, width: '100%' }} />
}
