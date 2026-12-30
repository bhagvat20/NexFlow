/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        navy: {
          950: '#070E1F',
          900: '#0B162C',
          800: '#112240',
          700: '#1B3358',
          600: '#274673',
        },
        brand: {
          50: '#EFF6FF',
          100: '#DBEAFE',
          200: '#BFDBFE',
          500: '#3B82F6',
          600: '#2563EB',
          700: '#1D4ED8',
          800: '#1E40AF',
        },
      },
      fontFamily: {
        sans: ['Inter', 'system-ui', '-apple-system', 'Segoe UI', 'Roboto', 'sans-serif'],
        mono: ['JetBrains Mono', 'Fira Code', 'ui-monospace', 'monospace'],
      },
      boxShadow: {
        card: '0 1px 3px 0 rgba(11, 22, 44, 0.06), 0 1px 2px -1px rgba(11, 22, 44, 0.04)',
        elevated: '0 10px 25px -5px rgba(11, 22, 44, 0.08), 0 8px 10px -6px rgba(11, 22, 44, 0.04)',
      },
    },
  },
  plugins: [],
};
