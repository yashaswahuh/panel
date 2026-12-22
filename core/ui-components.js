import { getPublisherBadge } from './tokens.js';

export function escapeHtml(str) {
  return String(str == null ? '' : str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function formatAttrs(attrs) {
  if (!attrs || typeof attrs !== 'object') return '';
  return Object.entries(attrs)
    .filter(([, v]) => v !== undefined && v !== null && v !== false)
    .map(([k, v]) => (v === true ? escapeHtml(k) : `${escapeHtml(k)}="${escapeHtml(v)}"`))
    .join(' ');
}

export function PanelSectionHeader({
  title = '',
  subtitle = '',
  actionLabel = '',
  actionAttrs = null,
  className = '',
} = {}) {
  const actAttrStr = formatAttrs(actionAttrs);
  return `
    <div class="panel-section-header ${escapeHtml(className)}">
      <div style="min-width:0;flex:1;">
        <h2 class="panel-section-title">${escapeHtml(title)}</h2>
        ${subtitle ? `<p class="panel-section-subtitle">${escapeHtml(subtitle)}</p>` : ''}
      </div>
      ${actionLabel ? `
        <button type="button" class="panel-section-action" ${actAttrStr}>
          <span>${escapeHtml(actionLabel)}</span>
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="5" y1="12" x2="19" y2="12"/><polyline points="12 5 19 12 12 19"/></svg>
        </button>
      ` : ''}
    </div>
  `.trim();
}

export function PanelChip({
  label = '',
  selected = false,
  dotColor = '',
  publisherId = '',
  iconHtml = '',
  className = '',
  attrs = null,
} = {}) {
  const resolvedDot = dotColor || (publisherId ? getPublisherBadge(publisherId).color : '');
  const attrStr = formatAttrs(attrs);
  return `
    <button type="button" class="panel-chip ${selected ? 'is-selected' : ''} ${escapeHtml(className)}" aria-pressed="${selected ? 'true' : 'false'}" ${attrStr}>
      ${resolvedDot ? `<span class="panel-chip-dot" style="background:${escapeHtml(selected ? 'currentColor' : resolvedDot)};"></span>` : ''}
      ${iconHtml || ''}
      <span>${escapeHtml(label)}</span>
    </button>
  `.trim();
}

export function PanelButton({
  label = '',
  variant = 'primary',
  iconHtml = '',
  disabled = false,
  type = 'button',
  className = '',
  attrs = null,
} = {}) {
  const variantCls = ['primary', 'secondary', 'tertiary'].includes(variant) ? `panel-btn--${variant}` : 'panel-btn--primary';
  const attrStr = formatAttrs(attrs);
  return `
    <button type="${escapeHtml(type)}" class="panel-btn ${variantCls} ${escapeHtml(className)}" ${disabled ? 'disabled' : ''} ${attrStr}>
      ${iconHtml || ''}
      <span>${escapeHtml(label)}</span>
    </button>
  `.trim();
}

export function PanelCoverCard({
  title = '',
  coverUrl = '',
  subtitle = '',
  badgeText = '',
  publisherId = '',
  progress = null,
  topEndHtml = '',
  className = '',
  attrs = null,
} = {}) {
  const pubDotColor = publisherId ? getPublisherBadge(publisherId).color : '';
  const pct = typeof progress === 'number' && Number.isFinite(progress)
    ? Math.max(0, Math.min(100, progress <= 1 ? Math.round(progress * 100) : Math.round(progress)))
    : 0;
  const attrStr = formatAttrs(attrs);

  return `
    <button type="button" class="panel-cover-card ${escapeHtml(className)}" ${attrStr}>
      <div class="panel-cover-frame">
        ${coverUrl
          ? `<img src="${escapeHtml(coverUrl)}" alt="${escapeHtml(title)}" class="panel-cover-img" loading="lazy" referrerpolicy="no-referrer" />`
          : `<div class="panel-cover-placeholder">${escapeHtml(title)}</div>`}
        ${badgeText ? `
          <span class="panel-cover-badge">
            ${pubDotColor ? `<span class="panel-chip-dot" style="width:5px;height:5px;background:${escapeHtml(pubDotColor)};"></span>` : ''}
            <span>${escapeHtml(badgeText)}</span>
          </span>
        ` : ''}
        ${topEndHtml ? `<div style="position:absolute;top:6px;right:6px;">${topEndHtml}</div>` : ''}
        ${pct > 0 ? `
          <div class="panel-cover-progress">
            <div class="panel-progress-bar"><div class="panel-progress-fill" style="width:${pct}%;"></div></div>
          </div>
        ` : ''}
      </div>
      <span class="panel-cover-title">${escapeHtml(title)}</span>
      ${subtitle ? `<span class="panel-cover-subtitle">${escapeHtml(subtitle)}</span>` : ''}
    </button>
  `.trim();
}

export function PanelEmptyState({
  iconHtml = '',
  title = '',
  message = '',
  primaryLabel = '',
  primaryAttrs = null,
  secondaryLabel = '',
  secondaryAttrs = null,
  className = '',
} = {}) {
  const defaultIcon = '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="12" cy="12" r="9"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>';
  return `
    <div class="panel-empty-state ${escapeHtml(className)}">
      <div class="panel-empty-icon">${iconHtml || defaultIcon}</div>
      ${title ? `<h3 class="panel-empty-title">${escapeHtml(title)}</h3>` : ''}
      ${message ? `<p class="panel-empty-message">${escapeHtml(message)}</p>` : ''}
      ${(primaryLabel || secondaryLabel) ? `
        <div class="panel-empty-actions">
          ${secondaryLabel ? PanelButton({ label: secondaryLabel, variant: 'secondary', attrs: secondaryAttrs }) : ''}
          ${primaryLabel ? PanelButton({ label: primaryLabel, variant: 'primary', attrs: primaryAttrs }) : ''}
        </div>
      ` : ''}
    </div>
  `.trim();
}

export function PanelErrorState({
  title = 'Something went wrong',
  message = '',
  retryLabel = 'Retry',
  retryAttrs = null,
  secondaryLabel = '',
  secondaryAttrs = null,
  className = '',
} = {}) {
  const errIcon = '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>';
  return PanelEmptyState({
    iconHtml: errIcon,
    title,
    message,
    primaryLabel: retryLabel,
    primaryAttrs: retryAttrs,
    secondaryLabel,
    secondaryAttrs,
    className,
  });
}

export function PanelSkeleton({
  variant = 'cover',
  count = 1,
  width = '100%',
  height = '16px',
  className = '',
} = {}) {
  const n = Math.max(1, parseInt(count, 10) || 1);
  const items = [];
  for (let i = 0; i < n; i++) {
    if (variant === 'row') {
      items.push(`
        <div class="panel-skeleton-row ${escapeHtml(className)}" style="display:flex;gap:12px;align-items:center;padding:12px;border-radius:12px;background:var(--panel-surface);">
          <div class="panel-skeleton-box" style="width:52px;aspect-ratio:2/3;border-radius:8px;flex-shrink:0;"></div>
          <div style="flex:1;display:flex;flex-direction:column;gap:8px;">
            <div class="panel-skeleton-box" style="width:75%;height:14px;border-radius:8px;"></div>
            <div class="panel-skeleton-box" style="width:45%;height:10px;border-radius:8px;"></div>
          </div>
        </div>
      `.trim());
    } else if (variant === 'box') {
      items.push(`<div class="panel-skeleton-box ${escapeHtml(className)}" style="width:${escapeHtml(width)};height:${escapeHtml(height)};"></div>`);
    } else {
      items.push(`
        <div class="panel-skeleton-cover ${escapeHtml(className)}" style="display:flex;flex-direction:column;gap:8px;">
          <div class="panel-skeleton-box" style="width:100%;aspect-ratio:2/3;border-radius:12px;"></div>
          <div class="panel-skeleton-box" style="width:85%;height:12px;border-radius:8px;"></div>
          <div class="panel-skeleton-box" style="width:55%;height:10px;border-radius:8px;"></div>
        </div>
      `.trim());
    }
  }
  return items.join('\n');
}

export function PanelSidePanel({
  id = '',
  title = '',
  subtitle = '',
  bodyHtml = '',
  footerHtml = '',
  open = false,
  className = '',
} = {}) {
  return `
    <aside ${id ? `id="${escapeHtml(id)}"` : ''} class="panel-side-panel ${open ? 'is-open' : ''} ${escapeHtml(className)}" role="dialog" aria-modal="true" aria-hidden="${open ? 'false' : 'true'}">
      <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;padding:16px;border-bottom:1px solid var(--panel-outline-subtle);">
        <div style="min-width:0;flex:1;">
          <h2 class="panel-section-title">${escapeHtml(title)}</h2>
          ${subtitle ? `<p class="panel-section-subtitle">${escapeHtml(subtitle)}</p>` : ''}
        </div>
        <button type="button" class="panel-section-action" data-panel-close aria-label="Close panel">✕</button>
      </div>
      <div style="flex:1;overflow:auto;padding:16px;">${bodyHtml}</div>
      ${footerHtml ? `<div style="padding:16px;border-top:1px solid var(--panel-outline-subtle);">${footerHtml}</div>` : ''}
    </aside>
  `.trim();
}

export function PanelToast({
  message = '',
  tone = 'default',
  actionLabel = '',
  actionAttrs = null,
  className = '',
} = {}) {
  const borderColor =
    tone === 'success' ? 'var(--panel-success)' :
    tone === 'warning' ? 'var(--panel-warning)' :
    tone === 'error' ? 'var(--panel-accent)' : 'var(--panel-outline)';
  const actStr = formatAttrs(actionAttrs);
  return `
    <div class="panel-toast ${escapeHtml(className)}" role="status" aria-live="polite" style="border-color:${borderColor};">
      <span>${escapeHtml(message)}</span>
      ${actionLabel ? `<button type="button" class="panel-section-action" ${actStr}>${escapeHtml(actionLabel)}</button>` : ''}
    </div>
  `.trim();
}

const api = {
  escapeHtml,
  PanelCoverCard,
  PanelSectionHeader,
  PanelChip,
  PanelButton,
  PanelEmptyState,
  PanelErrorState,
  PanelSkeleton,
  PanelSidePanel,
  PanelToast,
};

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, api, { ui: api });
}
