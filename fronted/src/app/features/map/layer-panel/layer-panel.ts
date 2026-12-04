import { Component, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { MatSliderModule } from '@angular/material/slider';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ASSET_SYMBOLS, CABLE_COLORS, DUCT_COLOR, STATUS_DASH, ZONE_COLORS } from '../feature-styles';
import { LayerId, LAYERS, STATUSES } from '../feature.models';
import { BaseLayer } from '../map-engine';
import { surveyMarkerUrl } from '../../surveys/survey-marker';
import { SURVEY_STATUSES } from '../../surveys/survey.models';

export interface LayerState {
  id: LayerId;
  visible: boolean;
  opacity: number;
  locked: boolean;
}

/** Base map switch, per-layer visibility / opacity / lock, and a legend that mirrors the map styles. */
@Component({
  selector: 'app-layer-panel',
  imports: [MatCheckboxModule, MatSliderModule, MatButtonModule, MatButtonToggleModule, MatIconModule, MatTooltipModule],
  templateUrl: './layer-panel.html',
  styleUrl: './layer-panel.scss',
})
export class LayerPanel {
  readonly states = input.required<LayerState[]>();
  readonly base = input.required<BaseLayer>();
  readonly changed = output<{ id: LayerId; patch: Partial<LayerState> }>();
  readonly baseChanged = output<BaseLayer>();
  /** Read-only survey points overlay. */
  readonly surveyPoints = input(true);
  readonly surveyPointsChanged = output<boolean>();

  protected readonly surveyStatuses = SURVEY_STATUSES;
  protected readonly markerUrl = surveyMarkerUrl;
  protected readonly surveyLegendOpen = signal(false);

  /** Top layer first, like a GIS layer list. */
  protected readonly layers = [...LAYERS].reverse();
  protected readonly expanded = signal<LayerId | null>('assets');
  protected readonly statuses = STATUSES;
  protected readonly dash = STATUS_DASH;

  protected state(id: LayerId): LayerState {
    return this.states().find((s) => s.id === id)!;
  }

  protected toggleLegend(id: LayerId): void {
    this.expanded.update((cur) => (cur === id ? null : id));
  }

  protected assetSymbol(type: string) {
    return ASSET_SYMBOLS[type];
  }

  protected cableStyle(type: string) {
    return CABLE_COLORS[type];
  }

  protected zoneColor(type: string): string {
    return ZONE_COLORS[type];
  }

  protected readonly ductColor = DUCT_COLOR;
  protected readonly pct = (v: number) => `${Math.round(v * 100)}%`;

  protected dashArray(d: number[] | undefined): string | null {
    return d ? d.map((n) => n / 2).join(' ') : null;
  }

  /** SVG polygon points for a regular shape centred in a 20×20 box. */
  protected shapePoints(shape: string, r: number): string {
    const c = 10;
    const pts = (n: number, start: number, radius: number) =>
      Array.from({ length: n }, (_, i) => {
        const a = start + (i * 2 * Math.PI) / n;
        return `${(c + radius * Math.sin(a)).toFixed(1)},${(c - radius * Math.cos(a)).toFixed(1)}`;
      }).join(' ');
    switch (shape) {
      case 'triangle':
        return pts(3, 0, r + 1);
      case 'diamond':
        return pts(4, 0, r + 1);
      default:
        return pts(4, Math.PI / 4, r * Math.SQRT2);
    }
  }
}
