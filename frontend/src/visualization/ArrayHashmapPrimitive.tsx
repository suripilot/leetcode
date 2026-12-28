import type { ReactElement, ReactNode } from 'react'
import { Box, Chip, Typography } from '@mui/material'
import type { PrimitiveRenderProps } from './primitives'
import type { VisualizationStep } from '../api/types'

/**
 * The `array-hashmap` primitive renderer (P5-u2 deliverable 4). Binds the
 * ACTUAL live step JSON (probed 2026-12-27, fixture committed at
 * src/test/fixtures/twoSumSteps.json):
 *
 * - scan   {array, index, value, target, hashmap, complement}
 * - lookup {hit, key, note?, hashmap, result?, foundAt?}   (final hit adds result/foundAt)
 * - record {key, array, hashmap, position}
 *
 * Array cells carry index + value; the current scan/record position is
 * highlighted, a final hit highlights the result positions, and the
 * complement is surfaced as a badge. Hashmap entries render from
 * `data.hashmap`; lookup `note` text is surfaced verbatim.
 */

// Type aliases (not interfaces): object-literal types carry implicit index
// signatures, so the `data is X` predicates below accept Record<string, unknown>.
type ScanData = {
  array: number[]
  index: number
  value: number
  target: number
  hashmap: Record<string, number>
  complement: number
}

type LookupData = {
  hit: boolean
  key: number
  note?: string
  hashmap: Record<string, number>
  result?: number[]
  foundAt?: number
}

type RecordData = {
  key: number
  array: number[]
  hashmap: Record<string, number>
  position: number
}

function isNumberArray(value: unknown): value is number[] {
  return Array.isArray(value) && value.every((entry) => typeof entry === 'number')
}

function isHashMap(value: unknown): value is Record<string, number> {
  return (
    typeof value === 'object' &&
    value !== null &&
    !Array.isArray(value) &&
    Object.values(value).every((entry) => typeof entry === 'number')
  )
}

function isScanData(data: Record<string, unknown>): data is ScanData {
  return (
    isNumberArray(data.array) &&
    typeof data.index === 'number' &&
    typeof data.value === 'number' &&
    typeof data.target === 'number' &&
    isHashMap(data.hashmap) &&
    typeof data.complement === 'number'
  )
}

function isLookupData(data: Record<string, unknown>): data is LookupData {
  return (
    typeof data.hit === 'boolean' &&
    typeof data.key === 'number' &&
    isHashMap(data.hashmap) &&
    (data.note === undefined || typeof data.note === 'string') &&
    (data.result === undefined || isNumberArray(data.result)) &&
    (data.foundAt === undefined || typeof data.foundAt === 'number')
  )
}

function isRecordData(data: Record<string, unknown>): data is RecordData {
  return (
    typeof data.key === 'number' &&
    isNumberArray(data.array) &&
    isHashMap(data.hashmap) &&
    typeof data.position === 'number'
  )
}

/**
 * The final lookup step carries `result` positions but no array payload, so
 * the renderer looks back through earlier steps of the same sequence for the
 * most recent array (scan/record steps carry it). Returns null when no
 * earlier step provides one.
 */
function findLatestArray(steps: VisualizationStep[], beforeIndex: number): number[] | null {
  for (let i = beforeIndex - 1; i >= 0; i -= 1) {
    const data = steps[i].data
    if (isScanData(data)) {
      return data.array
    }
    if (isRecordData(data)) {
      return data.array
    }
  }
  return null
}

interface ArrayRowProps {
  array: number[]
  /** 0-based position to highlight as "current" (primary). */
  currentIndex: number | null
  /** 0-based positions of a completed result (success). */
  resultIndices: number[]
  enlarged: boolean
}

function ArrayRow({ array, currentIndex, resultIndices, enlarged }: ArrayRowProps): ReactElement {
  const size = enlarged ? 'h-16 w-16 text-lg' : 'h-12 w-12 text-base'
  return (
    <Box className="flex flex-wrap gap-2" aria-label="Array visualization">
      {array.map((value, index) => {
        const isCurrent = index === currentIndex
        const isResult = resultIndices.includes(index)
        return (
          <Box
            key={index}
            className={`flex flex-col items-center justify-center rounded border-2 ${size}`}
            // Highlighted cells: filled main background + white text. The
            // previous light-bg + dark-text pairing failed WCAG AA contrast
            // (primary.dark on primary.light ~2:1, success ~3.3:1 — axe
            // color-contrast); white on main reaches ~5.7:1 / ~5.1:1.
            sx={
              isResult
                ? { borderColor: 'success.main', bgcolor: 'success.main', color: '#fff' }
                : isCurrent
                  ? { borderColor: 'primary.main', bgcolor: 'primary.main', color: '#fff' }
                  : { borderColor: 'divider' }
            }
            aria-label={`Position ${index}, value ${value}${isCurrent ? ', current' : ''}${
              isResult ? ', part of the result' : ''
            }`}
          >
            <Box component="span" sx={{ fontWeight: 700 }}>
              {value}
            </Box>
            // No opacity here: on highlighted cells the blended text failed // axe color-contrast
            (opacity 0.8 over the fill dropped the // effective contrast below 4.5:1).
            <Box component="span" sx={{ fontSize: '0.7rem' }}>
              [{index}]
            </Box>
          </Box>
        )
      })}
    </Box>
  )
}

function HashmapPanel({ hashmap }: { hashmap: Record<string, number> }): ReactElement {
  const entries = Object.entries(hashmap)
  return (
    <Box className="flex flex-col gap-1" aria-label="Hashmap state">
      <Typography variant="overline" color="text.secondary">
        Hashmap
      </Typography>
      {entries.length === 0 ? (
        <Typography variant="body2" color="text.secondary">
          empty
        </Typography>
      ) : (
        <Box className="flex flex-wrap gap-1">
          {entries.map(([value, position]) => (
            <Chip
              key={value}
              size="small"
              variant="outlined"
              color="secondary"
              label={`${value} at position ${position}`}
            />
          ))}
        </Box>
      )}
    </Box>
  )
}

export function renderArrayHashmapStep(props: PrimitiveRenderProps): ReactNode {
  const { step, steps, stepIndex, enlarged } = props
  const { action, target, data } = step

  let body: ReactNode
  if (action === 'scan' && isScanData(data)) {
    body = (
      <Box className="flex flex-col gap-3">
        <Box className="flex flex-wrap items-center gap-2">
          <Chip size="small" color="primary" label={`scanning position ${data.index}`} />
          <Chip
            size="small"
            variant="outlined"
            label={`complement = target ${data.target} - value ${data.value} = ${data.complement}`}
          />
        </Box>
        <ArrayRow
          array={data.array}
          currentIndex={data.index}
          resultIndices={[]}
          enlarged={enlarged}
        />
        <HashmapPanel hashmap={data.hashmap} />
      </Box>
    )
  } else if (action === 'lookup' && isLookupData(data)) {
    const resultArray =
      data.hit && data.result !== undefined && isNumberArray(data.result)
        ? findLatestArray(steps, stepIndex)
        : null
    body = (
      <Box className="flex flex-col gap-3">
        <Box className="flex flex-wrap items-center gap-2">
          <Chip
            size="small"
            color={data.hit ? 'success' : 'warning'}
            label={
              data.hit
                ? `hit - complement ${data.key} was seen`
                : `miss - complement ${data.key} not seen`
            }
          />
          {data.hit && data.foundAt !== undefined && (
            <Chip size="small" variant="outlined" label={`seen at position ${data.foundAt}`} />
          )}
        </Box>
        {data.note !== undefined && (
          <Typography variant="body2" aria-label="Step note">
            {data.note}
          </Typography>
        )}
        {resultArray !== null && data.result !== undefined && isNumberArray(data.result) && (
          <ArrayRow
            array={resultArray}
            currentIndex={null}
            resultIndices={data.result}
            enlarged={enlarged}
          />
        )}
        {resultArray === null &&
          data.hit &&
          data.result !== undefined &&
          isNumberArray(data.result) && (
            <Box className="flex flex-wrap gap-1" aria-label="Result positions">
              {data.result.map((position) => (
                <Chip key={position} size="small" color="success" label={`position ${position}`} />
              ))}
            </Box>
          )}
        <HashmapPanel hashmap={data.hashmap} />
      </Box>
    )
  } else if (action === 'record' && isRecordData(data)) {
    body = (
      <Box className="flex flex-col gap-3">
        <Box className="flex flex-wrap items-center gap-2">
          <Chip
            size="small"
            color="info"
            label={`recording ${data.key} at position ${data.position}`}
          />
        </Box>
        <ArrayRow
          array={data.array}
          currentIndex={data.position}
          resultIndices={[]}
          enlarged={enlarged}
        />
        <HashmapPanel hashmap={data.hashmap} />
      </Box>
    )
  } else {
    body = (
      <Typography variant="body2" color="text.secondary" aria-label="Unsupported step">
        Unsupported {action} step for the {target} target.
      </Typography>
    )
  }

  return (
    <Box className="flex flex-col gap-3">
      <Box className="flex flex-wrap items-center gap-2" aria-label="Step vocabulary">
        <Chip size="small" label={action} sx={{ fontWeight: 700 }} />
        <Chip size="small" variant="outlined" label={target} />
      </Box>
      {body}
    </Box>
  )
}
