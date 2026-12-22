# System audit against the architecture brief (23 Dec 2026)

Change request `8af8f570` asked for an end-to-end check of Solanki Booksellers against the brief. This file records what was checked on the branch `change/8af8f570`, which was cut from the repository's default branch, and what this change fixed.

Status key: **OK**: present and matches the brief. **FIXED**: gap closed in this change. **MISSING ON DEFAULT BRANCH**: built in an earlier change request, but that code is not on the default branch. **CONFIRM**: needs a decision from the owner.

## Most important finding

The default branch does **not** contain the code from three change requests that were marked complete:

| PR | Change | What the default branch shows |
|----|--------|-------------------------------|
| #7 | Website content changes (Anand ji positioning, "Genuine Books. Up to 30% Off.") | Home page has no "genuine" or "30%" copy |
| #8 | Unique invoice ID registry and duplicate-ingestion blocker | `SitePurchaseInvoiceRepository` has no `(supplier, invoice no)` lookup; `commit()` never checks for duplicates |
| #9 | Zero-Stock Master (catalogue seeding with 0 stock, Verify Shelf Count scanner) | `commit()` still creates new books with `stockOnHand = quantity` and adds copies to existing books straight away |

These PRs are probably still open or not merged. **Merge #7, #8 and #9 (in that order) before the next demo.** This change does not rebuild those features. A second copy would conflict with those PRs. The fixes here touch different files or different lines, so they should rebase cleanly. Expect a small conflict in `index.css` or `HomePage.tsx` if #7 rewrote those lines. If that happens, keep #7's copy and this change's colours.

## 1. Invoice intake and vision pipeline

| Check | Status | Evidence |
|-------|--------|----------|
| Gemini Flash vision parses bills to JSON with a schema | OK | `SiteGeminiInvoiceExtractor` (`gemini-2.5-flash` by default, `responseSchema`, temperature 0). The key comes from `GEMINI_API_KEY` and is never logged. |
| Fields: Invoice No, Date, Supplier, ISBN-13, Title, Publisher, Author, Qty, MRP, Disc %, Net Value | OK | Schema has `invoiceNo`, `invoiceDate`, `distributorName` (supplier), and per line `isbn13`, `title`, `author`, `publisher`, `quantity`, `unitMrp`, `discountPercent`, `unitNetRate`, `netValue`, `hsnCode` |
| IBD Pune bill layout | OK | Prompt is calibrated to the IBD tax invoice. The supplier is matched to the IBD row automatically. |
| Appa Balwant Chowk bill layout | FIXED | The prompt now describes the shorter local memo (Memo No, Particulars, Qty, Rate/MRP, Less %, Amount, usually no ISBN column) |
| Duplicate invoice blocker (supplier + invoice no) | MISSING ON DEFAULT BRANCH | Delivered in PR #8 |
| Zero-stock master ingestion (0 on hand, "Pending physical verification", hidden from in-stock storefront) | MISSING ON DEFAULT BRANCH | Delivered in PR #9. On the default branch, committing a bill still adds stock. |
| Multi-publisher / distributor mapping per ISBN with rates, discount and preferred supplier | OK | `SiteBookSource` and `SiteBookSourceService.recordFromInvoice` append or update per ISBN. There is a preferred flag. The Stock matrix has a "Publishers & distributors" panel. |

Live Gemini parsing could not be tested from the build pipeline: there is no API key in CI and no sample bill photos. To check it by hand, upload one IBD bill and one Appa Balwant Chowk memo in **Products desk → Bill intake**, then compare the draft against the paper.

## 2. Physical shelf audit and inventory activation

| Check | Status | Evidence |
|-------|--------|----------|
| Camera ISBN scan with 1-tap quantity buttons to activate stock | MISSING ON DEFAULT BRANCH | "Verify Shelf Count" mode is in PR #9. The default branch has Receive stock by scan, which adds copies without the seeded / pending-audit state. |
| Scanner library | OK | `@zxing/browser` and `@zxing/library` (PR #6) are in use |
| Cover and metadata enrichment: Google Books, then Open Library | OK | `SiteBookMetadataLookup` tries Google Books and falls back to Open Library. It runs at draft time and again at commit for new ISBNs (capped at 60 lookups). |

The "<0.5 s" target can only be measured on a phone in the stall. Lookup is a single indexed `findFirstByIsbn13` call, so the camera decode step will dominate.

## 3. Unified admin product desk

| Check | Status | Evidence |
|-------|--------|----------|
| One screen for catalogue, bill intake, counter checkout, restock and suppliers | OK | `AdminDeskPage` has tabs Stock matrix · Bill intake · Counter checkout · Restock · Suppliers · End of day, with live status pills (bills to verify, low, out, orders to review, approved not sent) |

## 4. Counter camera POS and payment

| Check | Status | Evidence |
|-------|--------|----------|
| Camera ISBN scanning into a cart | OK | `CounterSale.tsx` with `BarcodeScanner` |
| Live cart totals with the corridor discount | OK | Server-priced quote (`SiteCounterQuote`) |
| Dynamic UPI QR | OK | `QrCode` with a UPI deep link. Staff confirm the payment. |
| Razorpay card/UPI | OK | Server opens the order and verifies the signature before recording the sale |
| 1-tap stock decrement on sale | OK | `SiteCounterSaleService` takes stock off when a sale is recorded and puts it back when a sale is voided |

## 5. Restock and automated purchase orders

| Check | Status | Evidence |
|-------|--------|----------|
| 9:00 PM closing job | OK | `SiteRestockNightlyJob`, cron `0 0 21 * * *`, zone `Asia/Kolkata` |
| Quantities from 7-day sales velocity with a weekend buffer | OK | `SiteRestockService.suggest`: 7-day lookback, weekend days weighted ×1.5, plus the low-stock buffer |
| Grouped by preferred distributor | OK | `bookSourceService.preferredSupplierMap()`, with a per-line supplier switch and an option to make the new supplier preferred |
| Excel purchase orders | OK | `.xlsx` download for each order |
| WhatsApp review card for Anand, then send to distributor | OK | `reviewWhatsappUrl()` builds the card for the shop's own number. Each order has a supplier `wa.me` link. Sending is one tap and attaches the Excel file. |

The WhatsApp messages use `wa.me` links that Anand taps. They are not sent automatically, because no WhatsApp Business API is set up. This matches what was built before. Fully automatic sending would need WhatsApp Business API credentials.

## 6. Storefront and the hyperlocal corridor

| Check | Status | Evidence |
|-------|--------|----------|
| Wayfinding guide (opposite SGS Mall, beside Dorabjee's, Moledina Road, Camp) | OK | `/find-the-stall`: four illustrated steps, hours, maps, call and WhatsApp "I'm outside" buttons |
| Building name | CONFIRM | The site and the Google listing say **Atul** Chambers; the brief says **Atur** Chambers. The site copy was left unchanged. Confirm the correct spelling with Anand. |
| "Hold for 2 hours" corridor pickup | FIXED | Checkout already had the `HOLD_2H` pickup window. There is now a **Hold for 2 hours** button and dialog on each in-stock book page, shown while the stall is open. It adds the book and opens checkout with today's 2-hour hold already selected. It uses the normal order workflow, so the hold appears on Anand's order board. |
| WhatsApp instant book enquiry | OK | "Ask on WhatsApp" on every book page. The hold dialog also offers it. Floating links are in the footer and on the find-the-stall page. |
| Parchment and Oxblood palette (#FDFBF7, #5C1D24, #231F20, #C59B27, #1B4332) | FIXED | Oxblood, sumi text and evergreen already matched. The background was #FBF7EE washi and is now #FDFBF7. Brass is tuned to #C59B27. Hard-coded light text on oxblood (home hero, footer) now uses #FDFBF7. Dark mode is unchanged. |

## Not verifiable from code

- Live Gemini accuracy on real bills (needs `GEMINI_API_KEY` and sample bills).
- Scan speed on Anand's phone.
- Razorpay live mode (needs live keys; demo mode is used in CI).
