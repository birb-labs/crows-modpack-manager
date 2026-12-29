export type Messages = Record<string, string>;

export function text(messages: Messages, key: string, ...args: (string | number)[]): string {
  let next = 0;
  return (messages[key] ?? key).replace(/%[sd]/g, () => String(args[next++] ?? ""));
}

export function count(messages: Messages, key: string, amount: number): string {
  const one = `${key}.one`;
  return text(messages, amount === 1 && one in messages ? one : key, amount);
}
