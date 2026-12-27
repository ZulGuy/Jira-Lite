import { HttpErrorResponse } from '@angular/common/http';
import { userMessage } from './http-error';

describe('userMessage', () => {
  const of = (error: unknown) => userMessage(new HttpErrorResponse({ status: 400, error }), 'fallback');

  it('reads the message of a parsed body', () => {
    expect(of({ message: 'email: invalid' })).toBe('email: invalid');
  });

  // Requests with responseType 'text' get the JSON error body unparsed.
  it('reads the message of a JSON body that arrived as text', () => {
    expect(of('{"message":"email: invalid"}')).toBe('email: invalid');
  });

  it('keeps a plain text body', () => {
    expect(of('Username already exists')).toBe('Username already exists');
  });

  it('does not show a JSON body without a message', () => {
    expect(of('{"status":400}')).toBe('fallback');
  });
});
