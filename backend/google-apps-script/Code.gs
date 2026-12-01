/**
 * KING SHRYAN - private Backblaze B2 read-only gateway
 *
 * Deploy as a Google Apps Script Web App. This script only lists audio
 * objects and returns short-lived S3 SigV4 download URLs. It never uploads
 * or deletes files and never exposes the B2 application key to the app.
 *
 * Script Properties required:
 *   B2_KEY_ID       - Backblaze application key ID
 *   B2_APP_KEY      - Backblaze application key (secret)
 *   B2_BUCKET       - exact S3 bucket name
 *   B2_REGION       - e.g. us-east-005
 * Optional:
 *   B2_PREFIX       - folder prefix inside the bucket
 *   URL_TTL_SECONDS - default 3600; maximum 604800
 */

function doGet(e) {
  try {
    var props = PropertiesService.getScriptProperties();
    var cfg = {
      keyId: props.getProperty('B2_KEY_ID'),
      appKey: props.getProperty('B2_APP_KEY'),
      bucket: props.getProperty('B2_BUCKET'),
      region: props.getProperty('B2_REGION'),
      prefix: props.getProperty('B2_PREFIX') || '',
      ttl: Number(props.getProperty('URL_TTL_SECONDS') || 3600)
    };

    if (!cfg.keyId || !cfg.appKey || !cfg.bucket || !cfg.region) {
      return output({ ok: false, error: 'B2_SETTINGS_MISSING' });
    }

    var action = (e && e.parameter && e.parameter.action) || 'list';
    if (action !== 'list') return output({ ok: false, error: 'UNKNOWN_ACTION' });

    cfg.ttl = Math.max(60, Math.min(604800, cfg.ttl));
    var files = listAudioObjects(cfg);
    return output({
      ok: true,
      provider: 'Backblaze B2',
      bucketAccess: 'private',
      expiresIn: cfg.ttl,
      songs: files
    });
  } catch (err) {
    return output({ ok: false, error: 'B2_REQUEST_FAILED', message: String(err) });
  }
}

function output(value) {
  return ContentService.createTextOutput(JSON.stringify(value))
    .setMimeType(ContentService.MimeType.JSON);
}

function listAudioObjects(cfg) {
  var host = 's3.' + cfg.region + '.backblazeb2.com';
  var bucketPath = '/' + encodeURIComponent(cfg.bucket);
  var query = { 'list-type': '2' };
  if (cfg.prefix) query.prefix = cfg.prefix;

  var now = new Date();
  var amzDate = Utilities.formatDate(now, 'GMT', "yyyyMMdd'T'HHmmss'Z'");
  var shortDate = amzDate.substring(0, 8);
  var scope = shortDate + '/' + cfg.region + '/s3/aws4_request';
  var canonicalQuery = canonicalQueryString(query);
  var canonicalHeaders = 'host:' + host + '\n' +
    'x-amz-content-sha256:UNSIGNED-PAYLOAD\n' +
    'x-amz-date:' + amzDate + '\n';
  var signedHeaders = 'host;x-amz-content-sha256;x-amz-date';
  var canonicalRequest = 'GET\n' + bucketPath + '\n' + canonicalQuery + '\n' +
    canonicalHeaders + '\n' + signedHeaders + '\nUNSIGNED-PAYLOAD';
  var stringToSign = 'AWS4-HMAC-SHA256\n' + amzDate + '\n' + scope + '\n' +
    sha256Hex(canonicalRequest);
  var signature = hex(hmac(signingKey(cfg.appKey, shortDate, cfg.region), stringToSign));
  var authorization = 'AWS4-HMAC-SHA256 Credential=' + cfg.keyId + '/' + scope +
    ', SignedHeaders=' + signedHeaders + ', Signature=' + signature;

  var url = 'https://' + host + bucketPath + '?' + canonicalQuery;
  var response = UrlFetchApp.fetch(url, {
    method: 'get',
    muteHttpExceptions: true,
    headers: {
      'Authorization': authorization,
      'x-amz-date': amzDate,
      'x-amz-content-sha256': 'UNSIGNED-PAYLOAD'
    }
  });

  var status = response.getResponseCode();
  if (status < 200 || status >= 300) {
    throw new Error('Backblaze returned HTTP ' + status + ': ' +
      response.getContentText().substring(0, 400));
  }

  var document = XmlService.parse(response.getContentText());
  var root = document.getRootElement();
  var ns = root.getNamespace();
  var contents = root.getChildren('Contents', ns);
  var songs = [];

  contents.forEach(function(item) {
    var key = childText(item, 'Key', ns);
    if (!key || !/\.(mp3|m4a|aac|ogg|wav|flac|opus)$/i.test(key)) return;
    var title = key.substring(key.lastIndexOf('/') + 1).replace(/\.[^.]+$/, '');
    songs.push({
      id: key,
      title: title,
      artist: 'KING SHRYAN',
      url: presignedGetUrl(cfg, key),
      size: Number(childText(item, 'Size', ns) || 0)
    });
  });

  return songs;
}

function childText(parent, name, ns) {
  var child = parent.getChild(name, ns);
  return child ? child.getText() : '';
}

function presignedGetUrl(cfg, objectKey) {
  var host = 's3.' + cfg.region + '.backblazeb2.com';
  var path = '/' + encodeURIComponent(cfg.bucket) + '/' +
    objectKey.split('/').map(encodeURIComponent).join('/');
  var now = new Date();
  var amzDate = Utilities.formatDate(now, 'GMT', "yyyyMMdd'T'HHmmss'Z'");
  var shortDate = amzDate.substring(0, 8);
  var scope = shortDate + '/' + cfg.region + '/s3/aws4_request';
  var params = {
    'X-Amz-Algorithm': 'AWS4-HMAC-SHA256',
    'X-Amz-Credential': cfg.keyId + '/' + scope,
    'X-Amz-Date': amzDate,
    'X-Amz-Expires': String(cfg.ttl),
    'X-Amz-SignedHeaders': 'host'
  };
  var query = canonicalQueryString(params);
  var canonicalRequest = 'GET\n' + path + '\n' + query +
    '\nhost:' + host + '\n\nhost\nUNSIGNED-PAYLOAD';
  var stringToSign = 'AWS4-HMAC-SHA256\n' + amzDate + '\n' + scope + '\n' +
    sha256Hex(canonicalRequest);
  var signature = hex(hmac(signingKey(cfg.appKey, shortDate, cfg.region), stringToSign));
  return 'https://' + host + path + '?' + query + '&X-Amz-Signature=' + signature;
}

function canonicalQueryString(params) {
  return Object.keys(params).map(function(key) {
    return [awsEncode(key), awsEncode(String(params[key]))];
  }).sort(function(a, b) {
    return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0;
  }).map(function(pair) {
    return pair[0] + '=' + pair[1];
  }).join('&');
}

function awsEncode(value) {
  return encodeURIComponent(value).replace(/[!'()*]/g, function(c) {
    return '%' + c.charCodeAt(0).toString(16).toUpperCase();
  });
}

function signingKey(secret, date, region) {
  var kDate = hmac('AWS4' + secret, date);
  var kRegion = hmac(kDate, region);
  var kService = hmac(kRegion, 's3');
  return hmac(kService, 'aws4_request');
}

function hmac(key, value) {
  return Utilities.computeHmacSha256Signature(value, key);
}

function sha256Hex(value) {
  return hex(Utilities.computeDigest(
    Utilities.DigestAlgorithm.SHA_256, value, Utilities.Charset.UTF_8));
}

function hex(bytes) {
  return bytes.map(function(b) {
    var v = (b < 0 ? b + 256 : b).toString(16);
    return v.length === 1 ? '0' + v : v;
  }).join('');
}
