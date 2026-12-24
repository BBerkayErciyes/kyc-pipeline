import { useMutation, useQueryClient } from '@tanstack/react-query'
import { type DragEvent, useRef, useState } from 'react'
import { api } from '../api/client'
import { ErrorMessage } from './Feedback'

const MAX_BYTES = 10 * 1024 * 1024
const TYPES = ['image/jpeg', 'image/png']

/** Quick feedback only. The server checks the content again. */
function check(files: File[]): File {
  const [file] = files
  if (!file || files.length > 1) throw new Error('Please choose one file at a time.')
  if (!TYPES.includes(file.type)) throw new Error('Only JPEG and PNG images are accepted.')
  if (file.size > MAX_BYTES) throw new Error('The image is larger than 10 MB.')
  return file
}

export function UploadArea() {
  const queryClient = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [dragging, setDragging] = useState(false)
  const upload = useMutation({
    mutationFn: async (files: File[]) => api.upload(check(files)),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['documents'] }),
  })

  function onDrop(event: DragEvent) {
    event.preventDefault()
    setDragging(false)
    if (!upload.isPending) upload.mutate([...event.dataTransfer.files])
  }

  return (
    <section aria-label="Upload a document">
      <div
        className={dragging ? 'dropzone dropzone-active' : 'dropzone'}
        data-testid="dropzone"
        onDragOver={(event) => {
          event.preventDefault()
          setDragging(true)
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={onDrop}
      >
        <p>
          <strong>Drop a photo of the ID card here</strong>
          <span className="muted">JPEG or PNG, up to 10 MB</span>
        </p>
        <button
          type="button"
          className="button button-primary"
          disabled={upload.isPending}
          onClick={() => input.current?.click()}
        >
          {upload.isPending ? 'Uploading…' : 'Choose image'}
        </button>
        <input
          ref={input}
          type="file"
          accept={TYPES.join(',')}
          hidden
          aria-label="ID card image"
          onChange={(event) => {
            const files = [...(event.target.files ?? [])]
            // Lets the user choose the same file again after an error.
            event.target.value = ''
            if (files.length > 0) upload.mutate(files)
          }}
        />
      </div>
      {upload.isError && <ErrorMessage error={upload.error} />}
      {upload.isSuccess && (
        <p className="notice notice-success" role="status">
          Upload complete. The status below updates by itself.
        </p>
      )}
    </section>
  )
}
