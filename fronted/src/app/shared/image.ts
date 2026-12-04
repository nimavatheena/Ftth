/**
 * Shrinks a camera photo before upload: longest side ≤ maxDimension, re-encoded as JPEG.
 * Saves mobile data and upload time, and drops EXIF metadata (including the phone's GPS tag;
 * the point's own position is stored separately). Formats the browser can't decode (e.g. HEIC
 * outside Safari) are returned unchanged.
 */
export async function downscaleImage(
  file: File,
  maxDimension = 2048,
  quality = 0.85,
): Promise<{ blob: Blob; name: string }> {
  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
  } catch {
    return { blob: file, name: file.name };
  }
  const scale = Math.min(1, maxDimension / Math.max(bitmap.width, bitmap.height));
  const w = Math.round(bitmap.width * scale);
  const h = Math.round(bitmap.height * scale);
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  if (!ctx) return { blob: file, name: file.name };
  ctx.drawImage(bitmap, 0, 0, w, h);
  bitmap.close();
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality));
  if (!blob) return { blob: file, name: file.name };
  const base = file.name.replace(/\.[^.]*$/, '') || 'photo';
  return { blob, name: `${base}.jpg` };
}

export function formatBytes(n: number): string {
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${Math.round(n / 1024)} KB`;
  return `${(n / 1024 / 1024).toFixed(1)} MB`;
}
