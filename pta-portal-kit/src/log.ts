/** One line per event, with its level and time; quiet in tests unless PTA_LOG says otherwise. */
const quiet = process.env.NODE_ENV === 'test' && !process.env.PTA_LOG;

function line(level: string, message: string): string {
  return `${new Date().toISOString()} ${level.padEnd(5)} ${message}`;
}

export const log = {
  info(message: string): void {
    if (!quiet) console.log(line('INFO', message));
  },
  warn(message: string): void {
    if (!quiet) console.warn(line('WARN', message));
  },
  error(message: string): void {
    if (!quiet) console.error(line('ERROR', message));
  },
};
