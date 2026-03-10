import {Component, inject, OnDestroy, OnInit} from '@angular/core';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {InputText} from 'primeng/inputtext';
import {ToggleSwitch} from 'primeng/toggleswitch';
import {Button} from 'primeng/button';
import {ToastModule} from 'primeng/toast';
import {MessageService} from 'primeng/api';
import {MoonReaderService} from './moonreader.service';
import {UserService} from '../../../user-management/user.service';
import {filter, takeUntil} from 'rxjs/operators';
import {Subject} from 'rxjs';
import {TranslocoDirective, TranslocoService} from '@jsverse/transloco';

@Component({
  standalone: true,
  selector: 'app-moonreader-settings-component',
  imports: [
    DatePipe,
    FormsModule,
    InputText,
    ToggleSwitch,
    Button,
    ToastModule,
    TranslocoDirective
  ],
  providers: [MessageService],
  templateUrl: './moonreader-settings-component.html',
  styleUrls: ['./moonreader-settings-component.scss']
})
export class MoonReaderSettingsComponent implements OnInit, OnDestroy {
  syncEnabled = false;
  twoWaySyncEnabled = false;
  annotationSyncEnabled = false;
  moonReaderPath = '';
  lastSyncTime: string | null = null;
  settingsLoaded = false;
  syncing = false;

  private readonly messageService = inject(MessageService);
  private readonly moonReaderService = inject(MoonReaderService);
  private readonly userService = inject(UserService);
  private readonly t = inject(TranslocoService);

  private readonly destroy$ = new Subject<void>();
  hasPermission = false;

  ngOnInit() {
    let prevHasPermission = false;
    this.userService.userState$.pipe(
      filter(userState => !!userState?.user && userState.loaded),
      takeUntil(this.destroy$)
    ).subscribe(userState => {
      const currHasPermission = (userState.user?.permissions.canSyncMoonReader || userState.user?.permissions.admin) ?? false;
      this.hasPermission = currHasPermission;
      if (currHasPermission && !prevHasPermission) {
        this.loadSettings();
      }
      prevHasPermission = currHasPermission;
    });
  }

  private loadSettings() {
    this.moonReaderService.getSettings().subscribe({
      next: settings => {
        this.moonReaderPath = settings.moonReaderPath ?? '';
        this.syncEnabled = settings.syncEnabled;
        this.twoWaySyncEnabled = settings.twoWaySyncEnabled;
        this.annotationSyncEnabled = settings.annotationSyncEnabled;
        this.lastSyncTime = settings.lastSyncTime;
        this.settingsLoaded = true;
      },
      error: err => {
        if (err.status !== 404) {
          this.messageService.add({
            severity: 'error',
            summary: this.t.translate('common.error'),
            detail: this.t.translate('settingsDevice.moonreader.loadError')
          });
        }
        this.settingsLoaded = true;
      }
    });
  }

  onToggleEnabled(enabled: boolean) {
    this.moonReaderService.toggleSync(enabled).subscribe({
      next: () => {
        this.syncEnabled = enabled;
        this.messageService.add({
          severity: 'success',
          summary: this.t.translate('settingsDevice.moonreader.syncUpdated'),
          detail: enabled
            ? this.t.translate('settingsDevice.moonreader.syncEnabled')
            : this.t.translate('settingsDevice.moonreader.syncDisabled')
        });
      },
      error: () => {
        this.messageService.add({
          severity: 'error',
          summary: this.t.translate('settingsDevice.moonreader.syncUpdateFailed'),
          detail: this.t.translate('settingsDevice.moonreader.syncUpdateError')
        });
      }
    });
  }

  onToggleTwoWaySync(enabled: boolean) {
    this.moonReaderService.toggleTwoWaySync(enabled).subscribe({
      next: () => {
        this.twoWaySyncEnabled = enabled;
        this.messageService.add({
          severity: 'success',
          summary: this.t.translate('settingsDevice.moonreader.syncUpdated'),
          detail: enabled
            ? this.t.translate('settingsDevice.moonreader.twoWaySyncEnabled')
            : this.t.translate('settingsDevice.moonreader.twoWaySyncDisabled')
        });
      },
      error: () => {
        this.messageService.add({
          severity: 'error',
          summary: this.t.translate('settingsDevice.moonreader.syncUpdateFailed'),
          detail: this.t.translate('settingsDevice.moonreader.syncUpdateError')
        });
      }
    });
  }

  onToggleAnnotationSync(enabled: boolean) {
    this.moonReaderService.toggleAnnotationSync(enabled).subscribe({
      next: () => {
        this.annotationSyncEnabled = enabled;
        this.messageService.add({
          severity: 'success',
          summary: this.t.translate('settingsDevice.moonreader.syncUpdated'),
          detail: enabled
            ? this.t.translate('settingsDevice.moonreader.annotationSyncEnabled')
            : this.t.translate('settingsDevice.moonreader.annotationSyncDisabled')
        });
      },
      error: () => {
        this.messageService.add({
          severity: 'error',
          summary: this.t.translate('settingsDevice.moonreader.syncUpdateFailed'),
          detail: this.t.translate('settingsDevice.moonreader.syncUpdateError')
        });
      }
    });
  }

  savePath() {
    this.moonReaderService.updateSettings(this.moonReaderPath).subscribe({
      next: () => {
        this.messageService.add({
          severity: 'success',
          summary: this.t.translate('settingsDevice.moonreader.saved'),
          detail: this.t.translate('settingsDevice.moonreader.pathSaved')
        });
      },
      error: () => {
        this.messageService.add({
          severity: 'error',
          summary: this.t.translate('common.error'),
          detail: this.t.translate('settingsDevice.moonreader.pathError')
        });
      }
    });
  }

  onSyncNow() {
    this.syncing = true;
    this.moonReaderService.syncNow().subscribe({
      next: (result) => {
        this.syncing = false;
        this.lastSyncTime = new Date().toISOString();
        this.messageService.add({
          severity: 'success',
          summary: this.t.translate('settingsDevice.moonreader.syncComplete'),
          detail: this.t.translate('settingsDevice.moonreader.syncCompleteDetail', {count: result.synced, annotations: result.annotations})
        });
      },
      error: () => {
        this.syncing = false;
        this.messageService.add({
          severity: 'error',
          summary: this.t.translate('settingsDevice.moonreader.syncUpdateFailed'),
          detail: this.t.translate('settingsDevice.moonreader.syncNowError')
        });
      }
    });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }
}
