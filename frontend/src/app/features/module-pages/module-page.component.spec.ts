import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { of } from 'rxjs';
import { ModulePage } from './module-page.component';

describe('ModulePage', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ModulePage],
      providers: [
        {
          provide: ActivatedRoute,
          useValue: {
            data: of({ moduleId: 'sales' }),
            snapshot: { data: { moduleId: 'sales' } }
          }
        }
      ]
    }).compileComponents();
  });

  it('renders the route-selected module title, summary, and status', () => {
    const fixture = TestBed.createComponent(ModulePage);
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;

    expect(text).toContain('Sales');
    expect(text).toContain('checkout');
    expect(text).toContain('Not connected');
  });

  it('does not render fake data tables or metrics', () => {
    const fixture = TestBed.createComponent(ModulePage);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('table')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('R0.00');
  });
});
