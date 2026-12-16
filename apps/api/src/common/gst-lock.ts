import { BadRequestException } from '@nestjs/common';
import { monthName } from '@billing/shared';
import type { Tx } from './db.service';

/**
 * Once a month's GST return is filed, nothing dated in it may change: the app's figures must stay the
 * ones on the portal. Called wherever an invoice, credit note, purchase bill, debit note or an expense
 * with GST is saved, changed, cancelled or deleted, with every date involved (an edit: old and new).
 */
export async function refuseIfFiled(tx: Tx, businessId: string, dates: (string | Date | null | undefined)[]): Promise<void> {
  const s = await tx.businessSettings.findUnique({ where: { businessId }, select: { gstFiledTill: true } });
  if (!s?.gstFiledTill) return;
  const till = s.gstFiledTill.toISOString().slice(0, 10);
  const hit = dates.map((d) => (d instanceof Date ? d.toISOString().slice(0, 10) : d)).find((d) => d && d <= till);
  if (hit) throw new BadRequestException({ code: 'gst_filed', message: `The GST return for ${monthName(hit)} is filed, so entries dated in that month can’t be added, changed or cancelled. Use a later date, or the owner can reopen the month in GST › GST Check.`, field: 'date' });
}
