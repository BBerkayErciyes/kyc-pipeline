import { execFileSync } from 'node:child_process'
import path from 'node:path'

/** There is no API for creating admins, so this uses the database, as described in the README. */
export function makeAdmin(email: string): void {
  // E2E_DOCKER is "wsl --exec docker" on a Windows machine with Docker inside WSL.
  const [command, ...args] = (process.env.E2E_DOCKER ?? 'docker').split(' ')
  const sql = `UPDATE users SET role = 'ADMIN' WHERE email = '${email}'`
  const script = 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "$0"'
  const output = execFileSync(command!, [...args, 'compose', 'exec', '-T', 'postgres', 'sh', '-c', script, sql], {
    cwd: path.resolve(import.meta.dirname, '../..'),
    encoding: 'utf8',
  })
  if (!output.includes('UPDATE 1')) throw new Error(`Could not make ${email} an admin: ${output}`)
}
