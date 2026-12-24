export const storagePrefix = 'japanese-immersion:'

export function readStored<T>(key: string, fallback: T, area: 'localStorage' | 'sessionStorage' = 'localStorage'): T {
  try {
    return JSON.parse(window[area].getItem(storagePrefix + key) ?? 'null') as T ?? fallback
  } catch {
    return fallback
  }
}

export function writeStored(key: string, value: unknown, area: 'localStorage' | 'sessionStorage' = 'localStorage') {
  try {
    if (value === null) window[area].removeItem(storagePrefix + key)
    else window[area].setItem(storagePrefix + key, JSON.stringify(value))
  } catch {
    // The current session remains usable when the browser restricts storage.
  }
}
