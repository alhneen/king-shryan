# KING SHRYAN — private Backblaze B2 gateway

This is a read-only Google Apps Script gateway for the private Backblaze B2 bucket.
It lists audio files and creates short-lived S3-compatible pre-signed GET URLs.
It does not use Cloudflare and does not make the bucket public.

## Deploy once

1. Open https://script.google.com/ and create a new Apps Script project.
2. Copy the contents of `Code.gs` from this folder into the editor.
3. Open **Project Settings → Script Properties** and add:
   - `B2_KEY_ID`: your Backblaze application key ID
   - `B2_APP_KEY`: your Backblaze application key
   - `B2_BUCKET`: the exact bucket name shown in Backblaze
   - `B2_REGION`: `us-east-005`
   - optional `B2_PREFIX`: folder path, or leave empty
   - optional `URL_TTL_SECONDS`: `3600`
4. Deploy → New deployment → Web app.
5. Set **Execute as: Me** and **Who has access: Anyone**, then deploy.
6. Copy the Web App URL. Do not put either Backblaze key in the Android app or send it in chat.

The public endpoint is read-only. It returns audio object names and URLs that expire after the configured time. The Android app will use this endpoint to load the private library.

## Notes

- The bucket remains private.
- This gateway needs the Backblaze S3-compatible endpoint for the account's region.
- The key should be restricted to read/list access for this bucket if possible.
- Backblaze storage, download, and transaction charges/quotas still apply independently of the gateway.
