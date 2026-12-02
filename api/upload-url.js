const crypto = require("node:crypto");

const MAX_SIZE = 100 * 1024 * 1024;
const ALLOWED = /\.(mp3|m4a|aac|ogg|wav|flac|opus)$/i;

module.exports = async function handler(req, res) {
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");

  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
    return res.status(405).json({ ok: false, error: "METHOD_NOT_ALLOWED" });
  }

  const pin = String(req.headers["x-distribution-pin"] || "");
  if (!process.env.DISTRIBUTION_PIN || pin !== process.env.DISTRIBUTION_PIN) {
    return res.status(401).json({ ok: false, error: "INVALID_DISTRIBUTION_CODE", message: "رمز مكتب التوزيع غير صحيح." });
  }

  const body = req.body || {};
  const fileName = String(body.fileName || "").split(/[\\/]/).pop().trim();
  const contentType = String(body.contentType || "application/octet-stream").slice(0, 120);
  const size = Number(body.size || 0);

  if (!fileName || !ALLOWED.test(fileName) || !Number.isFinite(size) || size <= 0 || size > MAX_SIZE) {
    return res.status(400).json({ ok: false, error: "INVALID_FILE", message: "اختر ملفاً صوتياً صالحاً لا يتجاوز 100 ميغابايت." });
  }

  const cfg = {
    keyId: process.env.B2_KEY_ID,
    appKey: process.env.B2_APP_KEY,
    bucket: process.env.B2_BUCKET || "king-shryan-music",
    region: process.env.B2_REGION || "us-east-005"
  };
  if (!cfg.keyId || !cfg.appKey) {
    return res.status(503).json({ ok: false, error: "B2_CREDENTIALS_MISSING" });
  }

  try {
    const cleanName = fileName.normalize("NFKC").replace(/[^\p{L}\p{N}._ -]/gu, "_");
    const artist = String(body.artist || "KING SHRYAN").trim().slice(0,80).replace(/[^\\p{L}\\p{N} _-]/gu, "_") || "KING SHRYAN";
    const key = "songs/" + artist + "/" + Date.now() + "-" + crypto.randomBytes(5).toString("hex") + "-" + cleanName;
    const uploadUrl = presignedPutUrl(cfg, key);
    return res.status(200).json({ ok: true, uploadUrl, key, contentType });
  } catch (error) {
    console.error("KING SHRYAN upload URL error:", error);
    return res.status(500).json({ ok: false, error: "UPLOAD_URL_FAILED", message: "تعذر تجهيز رابط الرفع." });
  }
};

function enc(v) {
  return encodeURIComponent(String(v)).replace(/[!'()*]/g, c => "%" + c.charCodeAt(0).toString(16).toUpperCase());
}
function queryString(params) {
  return Object.keys(params).map(k => [enc(k), enc(params[k])])
    .sort((a,b) => a[0].localeCompare(b[0]))
    .map(x => x[0] + "=" + x[1]).join("&");
}
function hmac(key, value, hex) {
  const out = crypto.createHmac("sha256", key).update(value).digest();
  return hex ? out.toString("hex") : out;
}
function hash(v) { return crypto.createHash("sha256").update(v).digest("hex"); }
function signingKey(secret, date, region) {
  return hmac(hmac(hmac(hmac("AWS4" + secret, date), region), "s3"), "aws4_request");
}
function presignedPutUrl(cfg, key) {
  const host = "s3." + cfg.region + ".backblazeb2.com";
  const path = "/" + enc(cfg.bucket) + "/" + key.split("/").map(enc).join("/");
  const now = new Date();
  const amzDate = now.toISOString().replace(/[:-]|\.\d{3}/g, "");
  const date = amzDate.slice(0,8);
  const scope = date + "/" + cfg.region + "/s3/aws4_request";
  const params = {
    "X-Amz-Algorithm": "AWS4-HMAC-SHA256",
    "X-Amz-Credential": cfg.keyId + "/" + scope,
    "X-Amz-Date": amzDate,
    "X-Amz-Expires": "900",
    "X-Amz-SignedHeaders": "host"
  };
  const canonical = "PUT\n" + path + "\n" + queryString(params) +
    "\nhost:" + host + "\n\nhost\nUNSIGNED-PAYLOAD";
  const toSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n" + hash(canonical);
  const sig = hmac(signingKey(cfg.appKey, date, cfg.region), toSign, true);
  return "https://" + host + path + "?" + queryString(params) + "&X-Amz-Signature=" + sig;
}
