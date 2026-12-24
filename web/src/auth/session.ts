/**
 * Holds the access token. sessionStorage survives a reload, but is separate for each tab
 * and is cleared when the tab closes.
 */
const KEY = 'kyc.token'

const listeners = new Set<() => void>()
let expired = false

function notify() {
  listeners.forEach((listener) => listener())
}

export const session = {
  token: () => sessionStorage.getItem(KEY),
  /** True if the last session ended because the server refused the token. */
  hasExpired: () => expired,

  start(token: string) {
    expired = false
    sessionStorage.setItem(KEY, token)
    notify()
  },

  end(reason: 'signed-out' | 'expired') {
    expired = reason === 'expired'
    sessionStorage.removeItem(KEY)
    notify()
  },

  subscribe(listener: () => void) {
    listeners.add(listener)
    return () => {
      listeners.delete(listener)
    }
  },
}
