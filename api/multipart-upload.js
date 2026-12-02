const crypto = require("node:crypto");

const MAX_SIZE = 100 * 1024 * 1024;
const ALLOWED = /\.(mp3|m4a|aac|ogg|wav|flac|opus)$/i;

module.exports = async function handler(req, res) {
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
    return res.status(405).json({ok:false,error:"METHOD_NOT_ALLOWED"});
  }
  const pin = String(req.headers["x-distribution-pin"] || "");
  if (!process.env.DISTRIBUTION_PIN || pin !== process.env.DISTRIBUTION_PIN) {
    return res.status(401).json({ok:false,error:"INVALID_DISTRIBUTION_CODE",message:"رمز مكتب التوزيع غير صحيح."});
  }

  const cfg = {
    keyId:process.env.B2_KEY_ID, appKey:process.env.B2_APP_KEY,
    bucket:process.env.B2_BUCKET || "king-shryan-music",
    region:process.env.B2_REGION || "us-east-005"
  };
  if (!cfg.keyId || !cfg.appKey) return res.status(503).json({ok:false,error:"B2_CREDENTIALS_MISSING"});
  const body = req.body || {};
  const action = String(body.action || "");

  try {
    if (action === "init") {
      const fileName = String(body.fileName || "").split(/[\\/]/).pop().trim();
      const size = Number(body.size || 0);
      if (!fileName || !ALLOWED.test(fileName) || !Number.isFinite(size) || size <= 0 || size > MAX_SIZE) {
        return res.status(400).json({ok:false,error:"INVALID_FILE",message:"اختر ملفاً صوتياً صالحاً لا يتجاوز 100 ميغابايت."});
      }
      const cleanName = fileName.normalize("NFKC").replace(/[^\p{L}\p{N}._ -]/gu, "_");
      const artist = String(body.artist || "KING SHRYAN").trim().slice(0,80).replace(/[^\p{L}\p{N} _-]/gu, "_") || "KING SHRYAN";
      const key = "songs/" + artist + "/" + Date.now() + "-" + crypto.randomBytes(5).toString("hex") + "-" + cleanName;
      const xml = await signedS3Request(cfg, "POST", key, {uploads:""}, "");
      const uploadId = xmlValue(xml, "UploadId");
      if (!uploadId) throw new Error("لم يرجع التخزين معرّف الرفع المجزأ.");
      return res.status(200).json({ok:true,key,uploadId,partSize:8*1024*1024});
    }

    if (action === "part-url") {
      const key = safeKey(body.key);
      const uploadId = String(body.uploadId || "");
      const partNumber = Number(body.partNumber);
      if (!uploadId || !Number.isInteger(partNumber) || partNumber < 1 || partNumber > 10000) {
        return res.status(400).json({ok:false,error:"INVALID_PART"});
      }
      return res.status(200).json({ok:true,uploadUrl:presignedPartUrl(cfg,key,uploadId,partNumber)});
    }

    if (action === "complete") {
      const key = safeKey(body.key);
      const uploadId = String(body.uploadId || "");
      const parts = Array.isArray(body.parts) ? body.parts : [];
      if (!uploadId || !parts.length || parts.some((p,i) => Number(p.PartNumber) !== i+1 || !/^".+"$/.test(String(p.ETag || "")))) {
        return res.status(400).json({ok:false,error:"INVALID_PARTS",message:"بيانات أجزاء الأغنية غير مكتملة."});
      }
      const xml = "<CompleteMultipartUpload>" + parts.map(p =>
        "<Part><PartNumber>" + Number(p.PartNumber) + "</PartNumber><ETag>" + escapeXml(p.ETag) + "</ETag></Part>"
      ).join("") + "</CompleteMultipartUpload>";
      await signedS3Request(cfg,"POST",key,{uploadId},xml,"application/xml");
      return res.status(200).json({ok:true,message:"UPLOAD_COMPLETE"});
    }

    if (action === "abort") {
      const key = safeKey(body.key);
      const uploadId = String(body.uploadId || "");
      if (uploadId) await signedS3Request(cfg,"DELETE",key,{uploadId},"");
      return res.status(200).json({ok:true});
    }

    return res.status(400).json({ok:false,error:"UNKNOWN_ACTION"});
  } catch (error) {
    console.error("KING SHRYAN multipart upload error:",error);
    return res.status(502).json({ok:false,error:"B2_MULTIPART_FAILED",message:"تعذر إكمال الرفع إلى التخزين. حاول مرة أخرى."});
  }
};

function safeKey(value) {
  const key = String(value || "");
  if (!key.startsWith("songs/") || key.includes("..") || key.length > 1024) throw new Error("Invalid object key");
  return key;
}
function enc(v) {
  return encodeURIComponent(String(v)).replace(/[!'()*]/g,c => "%" + c.charCodeAt(0).toString(16).toUpperCase());
}
function canonicalQuery(params) {
  return Object.keys(params).map(k => [enc(k),enc(params[k])])
    .sort((a,b) => a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0)
    .map(x => x[0] + "=" + x[1]).join("&");
}
function hash(v) { return crypto.createHash("sha256").update(v).digest("hex"); }
function hmac(key,value,hex) {
  const out = crypto.createHmac("sha256",key).update(value).digest();
  return hex ? out.toString("hex") : out;
}
function signingKey(secret,date,region) {
  return hmac(hmac(hmac(hmac("AWS4"+secret,date),region),"s3"),"aws4_request");
}
function objectPath(key) {
  return "/" + enc("king-shryan-music-placeholder");
}
function pathFor(cfg,key) {
  return "/" + enc(cfg.bucket) + "/" + key.split("/").map(enc).join("/");
}
function timestamp() {
  const amzDate = new Date().toISOString().replace(/[:-]|\.\d{3}/g,"");
  return {amzDate,date:amzDate.slice(0,8)};
}
async function signedS3Request(cfg,method,key,query,body,contentType) {
  const host = "s3." + cfg.region + ".backblazeb2.com";
  const path = pathFor(cfg,key);
  const queryString = canonicalQuery(query);
  const url = "https://" + host + path + (queryString ? "?" + queryString : "");
  const payloadHash = hash(body);
  const {amzDate,date} = timestamp();
  const headers = {
    host,
    "x-amz-content-sha256":payloadHash,
    "x-amz-date":amzDate
  };
  if (contentType) headers["content-type"] = contentType;
  const signedHeaders = Object.keys(headers).sort().join(";");
  const canonicalHeaders = Object.keys(headers).sort().map(k => k + ":" + headers[k].trim() + "\n").join("");
  const canonicalRequest = method + "\n" + path + "\n" + queryString + "\n" +
    canonicalHeaders + "\n" + signedHeaders + "\n" + payloadHash;
  const scope = date + "/" + cfg.region + "/s3/aws4_request";
  const stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n" + hash(canonicalRequest);
  const signature = hmac(signingKey(cfg.appKey,date,cfg.region),stringToSign,true);
  const authorization = "AWS4-HMAC-SHA256 Credential=" + cfg.keyId + "/" + scope +
    ", SignedHeaders=" + signedHeaders + ", Signature=" + signature;
  const requestHeaders = {"x-amz-content-sha256":payloadHash,"x-amz-date":amzDate,"Authorization":authorization};
  if (contentType) requestHeaders["Content-Type"] = contentType;
  const response = await fetch(url,{method,headers:requestHeaders,body:body || undefined});
  const text = await response.text();
  if (!response.ok) throw new Error("B2 HTTP " + response.status + ": " + text.slice(0,500));
  return text;
}
function presignedPartUrl(cfg,key,uploadId,partNumber) {
  const host = "s3." + cfg.region + ".backblazeb2.com";
  const path = pathFor(cfg,key);
  const {amzDate,date} = timestamp();
  const scope = date + "/" + cfg.region + "/s3/aws4_request";
  const params = {
    "X-Amz-Algorithm":"AWS4-HMAC-SHA256",
    "X-Amz-Credential":cfg.keyId + "/" + scope,
    "X-Amz-Date":amzDate,
    "X-Amz-Expires":"3600",
    "X-Amz-SignedHeaders":"host",
    "partNumber":String(partNumber),
    "uploadId":uploadId
  };
  const query = canonicalQuery(params);
  const canonicalRequest = "PUT\n" + path + "\n" + query + "\nhost:" + host + "\n\nhost\nUNSIGNED-PAYLOAD";
  const stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n" + hash(canonicalRequest);
  const signature = hmac(signingKey(cfg.appKey,date,cfg.region),stringToSign,true);
  return "https://" + host + path + "?" + query + "&X-Amz-Signature=" + signature;
}
function xmlValue(xml,tag) {
  const match = String(xml).match(new RegExp("<" + tag + ">([\\s\\S]*?)</" + tag + ">"));
  return match ? match[1].replace(/&amp;/g,"&").replace(/&lt;/g,"<").replace(/&gt;/g,">") : "";
}
function escapeXml(value) {
  return String(value).replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;").replace(/"/g,"&quot;").replace(/'/g,"&apos;");
}