import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TennantService } from './tennant.service';
import { environment } from '../../environments/environment';

describe('TennantService', () => {
  const api = `${environment.apiUrl}/api/tennants`;
  let service: TennantService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(TennantService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('getAll requests the tenant list', () => {
    service.getAll().subscribe();
    const req = httpMock.expectOne(api);
    expect(req.request.method).toBe('GET');
    req.flush([]);
  });

  it('getByName requests a tenant by name', () => {
    service.getByName('acme').subscribe();
    const req = httpMock.expectOne(`${api}/acme`);
    expect(req.request.method).toBe('GET');
    req.flush({});
  });

  it('create posts the name as a query param without a body', () => {
    service.create('acme').subscribe();
    const req = httpMock.expectOne(r => r.url === api);
    expect(req.request.method).toBe('POST');
    expect(req.request.params.get('name')).toBe('acme');
    expect(req.request.body).toBeNull();
    req.flush({});
  });

  it('delete removes a tenant by id', () => {
    service.delete(7).subscribe();
    const req = httpMock.expectOne(`${api}/7`);
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });
});
