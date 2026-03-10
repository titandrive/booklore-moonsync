import {inject, Injectable} from '@angular/core';
import {Observable} from 'rxjs';
import {API_CONFIG} from '../../../../../core/config/api-config';
import {HttpClient} from '@angular/common/http';

export interface MoonReaderSettings {
  syncEnabled: boolean;
  twoWaySyncEnabled: boolean;
  annotationSyncEnabled: boolean;
  moonReaderPath: string;
  lastSyncTime: string | null;
}

@Injectable({
  providedIn: 'root'
})
export class MoonReaderService {

  private readonly url = `${API_CONFIG.BASE_URL}/api/v1/moonreader`;

  private http = inject(HttpClient);

  getSettings(): Observable<MoonReaderSettings> {
    return this.http.get<MoonReaderSettings>(`${this.url}/me`);
  }

  updateSettings(moonReaderPath: string): Observable<MoonReaderSettings> {
    return this.http.put<MoonReaderSettings>(`${this.url}/me`, {moonReaderPath});
  }

  toggleSync(enabled: boolean): Observable<void> {
    return this.http.patch<void>(`${this.url}/me/sync`, null, {
      params: {enabled: enabled.toString()}
    });
  }

  toggleTwoWaySync(enabled: boolean): Observable<void> {
    return this.http.patch<void>(`${this.url}/me/two-way-sync`, null, {
      params: {enabled: enabled.toString()}
    });
  }

  toggleAnnotationSync(enabled: boolean): Observable<void> {
    return this.http.patch<void>(`${this.url}/me/annotation-sync`, null, {
      params: {enabled: enabled.toString()}
    });
  }

  syncNow(): Observable<{ synced: number; annotations: number }> {
    return this.http.post<{ synced: number; annotations: number }>(`${this.url}/sync-now`, null);
  }
}
