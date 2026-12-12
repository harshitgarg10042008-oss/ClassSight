# ClassSight Business and Compliance Checklist

This is an operational checklist, not legal, tax, or regulatory advice.

## Registration and finance
- [ ] Register the business and confirm the GST registration or filing obligations with a qualified professional.
- [ ] Configure institutional billing, recurring terms, invoices, and owner-approved payment records.
- [ ] Keep GST 18% extra as a separate charge unless a professional advises otherwise.
- [ ] Record manual invoices and mark owner "paid" status only after evidence is retained.
- [ ] Do not add a payment gateway or collect card data under the localhost/Demo scope.

## Face data and minors
- [ ] Obtain professional and institutional privacy advice for face/biometric consent.
- [ ] For under-18 students, obtain guardian consent and keep the consent record and withdrawal workflow.
- [ ] Document purpose, retention, access, correction, export, and deletion procedures.
- [ ] Apply tenant isolation and CSRF checks to every data-changing operation.
- [ ] Complete a local data-protection impact review before real institutional use.

## Contracts and drafting
- [ ] Have a qualified lawyer review all DRAFT privacy, terms, refund/cancellation, DPA, and deletion text.
- [ ] Confirm refund/cancellation terms and prepaid-month treatment before accepting prepaid funds.
- [ ] Use written camera, service, retention, and support expectations; do not promise invented response times.

## Hosting and operations
- [ ] Decide whether hosting is local/on-premise, multi-campus, or managed.
- [ ] Configure HTTPS and local-network access; test a real phone only if the owner performs it.
- [ ] Test PostgreSQL dumps and restoration before production use.
- [ ] Configure backup, restore, retention, monitoring, secrets, and incident procedures.
- [ ] Review Mailpit versus SMTP and clearly label all SMS/WhatsApp integrations as stubs.

Items requiring a professional are deliberately marked for review. The app is not evidence of legal certainty.
