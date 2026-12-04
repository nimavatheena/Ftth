import { Icon, Style } from 'ol/style';
import { SURVEY_STATUS_STYLE, SurveyStatus } from './survey.models';

/** White glyph drawn inside the colored disc: the non-color cue for each status. */
const GLYPHS: Record<SurveyStatus, string> = {
  // hollow centre
  ASSIGNED: '<circle cx="12" cy="12" r="4" fill="#fff"/>',
  // ▶ in progress
  IN_PROGRESS: '<path d="M10 7.5v9l7-4.5z" fill="#fff"/>',
  // ↑ submitted (sent up for review)
  SUBMITTED: '<path d="M12 6.5l-4.5 5h3v5.5h3V11.5h3z" fill="#191919"/>',
  // ✓ approved
  APPROVED: '<path d="M7.5 12.5l3 3 6-6.5" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>',
  // ✕ rejected
  REJECTED: '<path d="M8.5 8.5l7 7M15.5 8.5l-7 7" stroke="#fff" stroke-width="2.4" stroke-linecap="round"/>',
};

/** 24×24 marker SVG (also used in the legend). */
export function surveyMarkerSvg(status: SurveyStatus): string {
  const color = SURVEY_STATUS_STYLE[status].color;
  return (
    `<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24">` +
    `<circle cx="12" cy="12" r="10" fill="${color}" stroke="#fff" stroke-width="2"/>${GLYPHS[status]}</svg>`
  );
}

export function surveyMarkerUrl(status: SurveyStatus): string {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(surveyMarkerSvg(status))}`;
}

const styles = new Map<string, Style>();

/** OpenLayers style for survey points on the network map (by their survey's status). */
export function surveyPointStyle(status: SurveyStatus, selected = false): Style {
  const key = `${status}|${selected}`;
  let s = styles.get(key);
  if (!s) {
    s = new Style({ image: new Icon({ src: surveyMarkerUrl(status), scale: selected ? 1.25 : 0.9 }), zIndex: selected ? 2 : 1 });
    styles.set(key, s);
  }
  return s;
}
