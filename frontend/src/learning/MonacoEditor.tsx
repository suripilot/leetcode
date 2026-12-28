import * as monaco from 'monaco-editor'
import { Editor, loader } from '@monaco-editor/react'
import editorWorker from 'monaco-editor/esm/vs/editor/editor.worker?worker'

/**
 * The Monaco wrapper (S3 — local bundling, ZERO CDN references): the loader
 * is pointed at the npm-bundled `monaco-editor` instance and the web worker
 * comes from a Vite `?worker` import. This module is reached ONLY through a
 * dynamic import (WorkspaceSection's React.lazy), so monaco-editor lands in
 * its OWN async chunk — never in the LearnProblemPage initial chunk.
 */

loader.config({ monaco })

// Java judging needs only the base editor worker (no language services).
self.MonacoEnvironment = {
  getWorker(): Worker {
    return new editorWorker()
  },
}

export interface MonacoEditorProps {
  value: string
  onChange: (value: string) => void
}

export default function MonacoEditor({ value, onChange }: MonacoEditorProps) {
  return (
    <Editor
      height="360px"
      language="java"
      theme="vs-dark"
      value={value}
      onChange={(next) => onChange(next ?? '')}
      options={{
        minimap: { enabled: false },
        fontSize: 14,
        scrollBeyondLastLine: false,
        automaticLayout: true,
      }}
    />
  )
}
