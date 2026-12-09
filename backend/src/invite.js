import { randomInt } from 'node:crypto';

// Sem 0/O e 1/I, para não confundir na hora de digitar.
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

export const inviteCode = () => Array.from({ length: 8 }, () => ALPHABET[randomInt(ALPHABET.length)]).join('');
