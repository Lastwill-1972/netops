<script setup>
const props = defineProps({ name: { type: String, required: true }, size: { type: [Number, String], default: 18 } })

const paths = {
  dashboard: 'M4 4h6v6H4zM14 4h6v4h-6zM14 10h6v10h-6zM4 12h6v8H4z',
  alarm: 'M12 3a5 5 0 0 0-5 5v3.6L5.6 15h12.8L17 11.6V8a5 5 0 0 0-5-5ZM10 18a2 2 0 0 0 4 0',
  ticket: 'M6 3h9l3 3v15H6zM9 3v4h6M9 12h6M9 16h4',
  site: 'M4 4h16v5H4zM4 11h16v4H4zM8 17h8v3H8zM7 6.5h1M7 13h1',
  chart: 'M4 20V6M4 20h16M8 16V11M12 16V8M16 16v-4M20 16V6',
  log: 'M5 4h14v16H5zM8 8h8M8 12h8M8 16h5',
  ai: 'M12 3l1.8 4.7L18.5 9l-4.7 1.8L12 15.5l-1.8-4.7L5.5 9l4.7-1.3zM17.5 15l.9 2.3 2.3.7-2.3.9-.9 2.1-.9-2.1-2.3-.9 2.3-.7z',
  search: 'M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13ZM15.4 15.4 20 20',
  user: 'M12 4a4 4 0 1 0 0 8 4 4 0 0 0 0-8ZM4.5 20c.8-3.4 3.8-5.2 7.5-5.2s6.7 1.8 7.5 5.2',
  plus: 'M12 5v14M5 12h14',
  refresh: 'M20 12a8 8 0 1 1-2.3-5.6M20 4v4h-4',
  download: 'M12 4v10M8 11l4 4 4-4M5 19h14',
  upload: 'M12 16V6M8 9l4-4 4 4M5 20h14',
  close: 'M6 6l12 12M18 6 6 18',
  left: 'M14 6l-6 6 6 6',
  right: 'M10 6l6 6-6 6',
  check: 'M5 12.5 10 17.5 19 7',
  clock: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16ZM12 8v4.6l3 1.8',
  warning: 'M12 4 21 19H3zM12 10v3.4M12 16.4v.2',
  logout: 'M14 5h4a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-4M10 8l-4 4 4 4M6 12h9',
  filter: 'M4 6h16M7 12h10M10 18h4',
  settings: 'M4 7h10M18 7h2M4 17h2M10 17h10M14 4v6M8 14v6',
  monitor: 'M3 12h4l2-5 4 10 2-5h6',
  topology: 'M4 4h6v5H4zM14 15h6v5h-6zM4 15h6v5H4zM7 9v6M10 6.5h4v11h-2',
  book: 'M5 4h10a2 2 0 0 1 2 2v14H7a2 2 0 0 1-2-2zM7 16h10M9 8h5M9 11h5',
}
</script>

<template>
  <svg :width="size" :height="size" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5"
       stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path :d="paths[name] || paths.dashboard" />
  </svg>
</template>
