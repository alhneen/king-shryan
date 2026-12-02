const crypto = require("node:crypto");

const TTL_SECONDS = 3600;
const AUDIO_EXTENSIONS = /\.(mp3|m4a|aac|ogg|wav|flac|opus)$/i;

module.exports = async function handler(req, res) {
  res.setHeader("Cache-Control", "public, s-maxage=60, stale-while-revalidate=30");
  res.setHeader("Content-Type", "application/json; charset=utf-8");

  if (req.method !== "GET") {
    res.setHeader("Allow", "GET");
    return res.status(405).json({ ok: false, error: "METHOD_NOT_ALLOWED" });
  }

  const cfg = {
    keyId: process.env.B2_KEY_ID,
    appKey: process.env.B2_APP_KEY,
    bucket: process.env.B2_BUCKET || "king-shryan-music",
    region: process.env.B2_REGION || "us-east-005",
    prefix: process.env.B2_PREFIX || ""
  };

  if (!cfg.keyId || !cfg.appKey) {
    return res.status(503).json({
      ok: false,
      error: "B2_CREDENTIALS_MISSING",
      message: "B2 credentials must be configured in Vercel environment variables."
    });
  }

  try {
    const songs = await listAudioObjects(cfg);
    return res.status(200).json({
      ok: true,
      provider: "Backblaze B2",
      bucket: cfg.bucket,
      bucketAccess: "private",
      expiresIn: TTL_SECONDS,
      songs
    });
  } catch (error) {
    console.error("KING SHRYAN B2 list error:", error);
    return res.status(502).json({
      ok: false,
      error: "B2_REQUEST_FAILED",
      message: "تعذر الاتصال بمكتبة التخزين الخاصة."
    });
  }
};

function awsEncode(value) {
  return encodeURIComponent(String(value)).replace(/[!'()*]/g, c =>
    "%" + c.charCodeAt(0).toString(16).toUpperCase()
  );
}

function canonicalQuery(params) {
  return Object.keys(params)
    .map(key => [awsEncode(key), awsEncode(params[key])])
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(pair => pair[0] + "=" + pair[1])
    .join("&");
}

function hmac(key, value, encoding) {
  const result = crypto.createHmac("sha256", key).update(value).digest();
  return encoding === "hex" ? result.toString("hex") : result;
}

function sha256(value) {
  return crypto.createHash("sha256").update(value).digest("hex");
}

function signingKey(secret, date, region) {
  const dateKey = hmac("AWS4" + secret, date);
  const regionKey = hmac(dateKey, region);
  const serviceKey = hmac(regionKey, "s3");
  return hmac(serviceKey, "aws4_request");
}

function encodeObjectPath(key) {
  return key.split("/").map(awsEncode).join("/");
}

function signedListUrl(cfg, continuationToken) {
  const host = "s3." + cfg.region + ".backblazeb2.com";
  const path = "/" + awsEncode(cfg.bucket);
  const params = { "list-type": "2" };
  if (cfg.prefix) params.prefix = cfg.prefix;
  if (continuationToken) params["continuation-token"] = continuationToken;

  const now = new Date();
  const amzDate = now.toISOString().replace(/[:-]|\.\d{3}/g, "");
  const date = amzDate.slice(0, 8);
  const scope = date + "/" + cfg.region + "/s3/aws4_request";
  const query = canonicalQuery(params);
  const headers = "host:" + host + "\n" +
    "x-amz-content-sha256:UNSIGNED-PAYLOAD\n" +
    "x-amz-date:" + amzDate + "\n";
  const signedHeaders = "host;x-amz-content-sha256;x-amz-date";
  const canonicalRequest = "GET\n" + path + "\n" + query + "\n" +
    headers + "\n" + signedHeaders + "\nUNSIGNED-PAYLOAD";
  const stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" +
    scope + "\n" + sha256(canonicalRequest);
  const signature = hmac(signingKey(cfg.appKey, date, cfg.region), stringToSign, "hex");
  const authorization = "AWS4-HMAC-SHA256 Credential=" + cfg.keyId + "/" + scope +
    ", SignedHeaders=" + signedHeaders + ", Signature=" + signature;

  return {
    url: "https://" + host + path + "?" + query,
    headers: {
      Authorization: authorization,
      "x-amz-date": amzDate,
      "x-amz-content-sha256": "UNSIGNED-PAYLOAD"
    }
  };
}

function presignedGetUrl(cfg, objectKey) {
  const host = "s3." + cfg.region + ".backblazeb2.com";
  const path = "/" + awsEncode(cfg.bucket) + "/" + encodeObjectPath(objectKey);
  const now = new Date();
  const amzDate = now.toISOString().replace(/[:-]|\.\d{3}/g, "");
  const date = amzDate.slice(0, 8);
  const scope = date + "/" + cfg.region + "/s3/aws4_request";
  const params = {
    "X-Amz-Algorithm": "AWS4-HMAC-SHA256",
    "X-Amz-Credential": cfg.keyId + "/" + scope,
    "X-Amz-Date": amzDate,
    "X-Amz-Expires": String(TTL_SECONDS),
    "X-Amz-SignedHeaders": "host"
  };
  const query = canonicalQuery(params);
  const canonicalRequest = "GET\n" + path + "\n" + query +
    "\nhost:" + host + "\n\nhost\nUNSIGNED-PAYLOAD";
  const stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" +
    scope + "\n" + sha256(canonicalRequest);
  const signature = hmac(signingKey(cfg.appKey, date, cfg.region), stringToSign, "hex");
  return "https://" + host + path + "?" + query + "&X-Amz-Signature=" + signature;
}

function xmlValue(block, tag) {
  const match = block.match(new RegExp("<" + tag + ">([\\s\\S]*?)</" + tag + ">"));
  if (!match) return "";
  return match[1]
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'");
}

async function listAudioObjects(cfg) {
  const songs = [];
  let continuationToken = "";

  for (let page = 0; page < 20; page++) {
    const signed = signedListUrl(cfg, continuationToken);
    const response = await fetch(signed.url, { headers: signed.headers });
    const xml = await response.text();

    if (!response.ok) {
      throw new Error("Backblaze S3 returned HTTP " + response.status + ": " + xml.slice(0, 300));
    }

    const blocks = xml.match(/<Contents>[\s\S]*?<\/Contents>/g) || [];
    for (const block of blocks) {
      const key = xmlValue(block, "Key");
      if (!key || !AUDIO_EXTENSIONS.test(key)) continue;
      const parts = key.split("/");
      const fileName = parts.pop();
      const artist = parts.length > 1 ? parts[parts.length - 1] : "KING SHRYAN";
      songs.push({
        id: key,
        title: fileName.replace(/\.[^.]+$/, ""),
        artist,
        url: presignedGetUrl(cfg, key)
      });
    }

    const truncated = xmlValue(xml, "IsTruncated") === "true";
    continuationToken = xmlValue(xml, "NextContinuationToken");
    if (!truncated || !continuationToken) break;
  }

  return songs;
};
