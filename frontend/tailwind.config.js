/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        // NexFlow Theme: Midnight Obsidian Indigo + Electric Violet/Cyan Control Room
        navy: {
          950: '#090914',
          900: '#101226',
          800: '#181C3A',
          700: '#242952',
          600: '#343B70',
        },
        brand: {
          50: '#EEF2FF',
          100: '#E0E7FF',
          200: '#C7D2FE',
          500: '#6366F1',
          600: '#4F46E5',
          700: '#4338CA',
          800: '#3730A3',
        },
        teal: {
          50: '#EEF2FF',
          100: '#E0E7FF',
          200: '#C7D2FE',
          300: '#A5B4FC',
          400: '#818CF8',
          500: '#6366F1',
          600: '#4F46E5',
          700: '#4338CA',
        },
      },
      fontFamily: {
        sans: ['Inter', 'system-ui', '-apple-system', 'Segoe UI', 'Roboto', 'sans-serif'],
        mono: ['JetBrains Mono', 'Fira Code', 'ui-monospace', 'monospace'],
      },
      boxShadow: {
        card: '0 1px 3px 0 rgba(16, 18, 38, 0.06), 0 1px 2px -1px rgba(16, 18, 38, 0.04)',
        elevated: '0 10px 25px -5px rgba(79, 70, 229, 0.10), 0 8px 10px -6px rgba(16, 18, 38, 0.05)',
      },
    },
  },
  plugins: [],
};
