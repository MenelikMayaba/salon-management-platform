import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { map } from 'rxjs';
import { findModuleDefinition } from './module-registry';

@Component({
  selector: 'sms-module-page',
  templateUrl: './module-page.component.html',
  styleUrl: './module-page.component.scss'
})
export class ModulePage {
  private readonly route = inject(ActivatedRoute);

  protected readonly module = toSignal(
    this.route.data.pipe(
      map((data) => findModuleDefinition(data['moduleId'] as string))
    ),
    { initialValue: findModuleDefinition(this.route.snapshot.data['moduleId'] as string) }
  );
}
