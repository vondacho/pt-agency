/** Jackson's {@code non-null}, as Quarkus had it: a null property is left out of the JSON sent or answered. */
export function withoutNulls(_key: string, value: unknown): unknown {
  return value === null ? undefined : value;
}
