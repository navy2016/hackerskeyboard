package org.pocketworkstation.pckeyboard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.util.Log;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PluginManager extends BroadcastReceiver {
    private static String TAG = "PCKeyboard";
    private static String HK_INTENT_DICT = "org.pocketworkstation.DICT";
    private static String SOFTKEYBOARD_INTENT_DICT = "com.menny.android.anysoftkeyboard.DICTIONARY";
    private static String SOFTKEYBOARD_DICT_RESOURCE_METADATA_NAME = "com.menny.android.anysoftkeyboard.dictionaries";
    private LatinIME mIME;

    // Apparently anysoftkeyboard doesn't use ISO 639-1 language codes for its locales?
    // Add exceptions as needed.
    private static Map<String, String> SOFTKEYBOARD_LANG_MAP = new HashMap<String, String>();

    static {
        SOFTKEYBOARD_LANG_MAP.put("dk", "da");
    }

    private static Map<String, DictPluginSpec> mPluginDicts =
            new HashMap<String, DictPluginSpec>();

    PluginManager(LatinIME ime) {
        super();
        mIME = ime;
    }

    static interface DictPluginSpec {
        BinaryDictionary getDict(Context context);
    }

    static void getSoftKeyboardDictionaries(PackageManager packageManager) {
        Intent dictIntent = new Intent(SOFTKEYBOARD_INTENT_DICT);
        List<ResolveInfo> dictPacks = packageManager.queryBroadcastReceivers(
                dictIntent, PackageManager.GET_META_DATA);
        for (ResolveInfo ri : dictPacks) {
            ApplicationInfo appInfo = ri.activityInfo.applicationInfo;
            String pkgName = appInfo.packageName;
            boolean success = false;
            try {
                Resources res = packageManager.getResourcesForApplication(appInfo);
                //Log.i(TAG, "Found dictionary plugin package: " + pkgName);
                int dictId = res.getIdentifier("dictionaries", "xml", pkgName);
                if (dictId == 0) {
                    try {
                        dictId = ri.activityInfo.metaData.getInt(SOFTKEYBOARD_DICT_RESOURCE_METADATA_NAME);
                    } catch (Exception e) {
                    }
                }
                if (dictId == 0)
                    continue;
                String assetName = null;
                int resId = 0;
                String lang = null;
                try (XmlResourceParser xrp = res.getXml(dictId)) {
                    int events = 0;
                    int current = xrp.getEventType();
                    while (current != XmlResourceParser.END_DOCUMENT) {
                        if (++events > 4096) throw new IllegalArgumentException("Dictionary metadata too large");
                        if (current == XmlResourceParser.START_TAG) {
                            String tag = xrp.getName();
                            if (tag != null) {
                                if (tag.equals("Dictionary")) {
                                    lang = xrp.getAttributeValue(null, "locale");
                                    String convLang = SOFTKEYBOARD_LANG_MAP.get(lang);
                                    if (convLang != null) lang = convLang;
                                    String type = xrp.getAttributeValue(null, "type");
                                    if (type == null || type.equals("raw") || type.equals("binary") || type.equals("binary_resource")) {
                                        assetName = xrp.getAttributeValue(null, "dictionaryAssertName"); // sic
                                        resId = xrp.getAttributeResourceValue(null, "dictionaryResourceId", 0);
                                    } else {
                                        Log.w(TAG, "Unsupported AnySoftKeyboard dict type " + type);
                                    }
                                    //Log.i(TAG, "asset=" + assetName + " lang=" + lang);
                                }
                            }
                        }
                        xrp.next();
                        current = xrp.getEventType();
                    }
                } catch (XmlPullParserException e) {
                    Log.w(TAG, "Skipping invalid dictionary metadata: " + pkgName);
                    continue;
                } catch (IOException e) {
                    Log.w(TAG, "Skipping unreadable dictionary metadata: " + pkgName);
                    continue;
                }

                if ((assetName == null && resId == 0) || lang == null || lang.isEmpty()
                        || lang.length() > 32) continue;
                DictPluginSpec spec = new DictPluginSpecSoftKeyboard(pkgName, assetName, resId);
                mPluginDicts.put(lang, spec);
                Log.i(TAG, "Found plugin dictionary: lang=" + lang + ", pkg=" + pkgName);
                success = true;
            } catch (NameNotFoundException | RuntimeException e) {
                Log.w(TAG, "Skipping invalid dictionary plugin: " + pkgName, e);
            } finally {
                if (!success) {
                    Log.i(TAG, "failed to load plugin dictionary spec from " + pkgName);
                }
            }
        }
    }

    static void getHKDictionaries(PackageManager packageManager) {
        Intent dictIntent = new Intent(HK_INTENT_DICT);
        List<ResolveInfo> dictPacks = packageManager.queryIntentActivities(dictIntent, 0);
        for (ResolveInfo ri : dictPacks) {
            ApplicationInfo appInfo = ri.activityInfo.applicationInfo;
            String pkgName = appInfo.packageName;
            boolean success = false;
            try {
                Resources res = packageManager.getResourcesForApplication(appInfo);
                //Log.i(TAG, "Found dictionary plugin package: " + pkgName);
                int langId = res.getIdentifier("dict_language", "string", pkgName);
                if (langId == 0) continue;
                String lang = res.getString(langId);
                if (lang.isEmpty() || lang.length() > 32) continue;
                int[] rawIds = null;

                // Try single-file version first
                int rawId = res.getIdentifier("main", "raw", pkgName);
                if (rawId != 0) {
                    rawIds = new int[]{rawId};
                } else {
                    // try multi-part version
                    int parts = 0;
                    List<Integer> ids = new ArrayList<Integer>();
                    while (parts < 32) {
                        int id = res.getIdentifier("main" + parts, "raw", pkgName);
                        if (id == 0) break;
                        ids.add(id);
                        ++parts;
                    }
                    if (parts == 0) continue; // no parts found
                    rawIds = new int[parts];
                    for (int i = 0; i < parts; ++i) rawIds[i] = ids.get(i);
                }
                DictPluginSpec spec = new DictPluginSpecHK(pkgName, rawIds);
                mPluginDicts.put(lang, spec);
                Log.i(TAG, "Found plugin dictionary: lang=" + lang + ", pkg=" + pkgName);
                success = true;
            } catch (NameNotFoundException | RuntimeException e) {
                Log.w(TAG, "Skipping invalid dictionary plugin: " + pkgName, e);
            } finally {
                if (!success) {
                    Log.i(TAG, "failed to load plugin dictionary spec from " + pkgName);
                }
            }
        }
    }

    static private abstract class DictPluginSpecBase
            implements DictPluginSpec {
        String mPackageName;

        Resources getResources(Context context) {
            PackageManager packageManager = context.getPackageManager();
            Resources res = null;
            try {
                ApplicationInfo appInfo = packageManager.getApplicationInfo(mPackageName, 0);
                res = packageManager.getResourcesForApplication(appInfo);
            } catch (NameNotFoundException e) {
                Log.i(TAG, "couldn't get resources");
            }
            return res;
        }

        abstract InputStream[] getStreams(Resources res);

        public BinaryDictionary getDict(Context context) {
            try {
                Resources res = getResources(context);
                if (res == null) return null;
                InputStream[] dicts = getStreams(res);
                if (dicts == null) return null;
                BinaryDictionary dict = new BinaryDictionary(context, dicts, Suggest.DIC_MAIN);
                if (dict.getSize() == 0) {
                    dict.close();
                    return null;
                }
                return dict;
            } catch (RuntimeException | LinkageError e) {
                Log.w(TAG, "Skipping unusable dictionary plugin: " + mPackageName, e);
                return null;
            }
        }

        InputStream[] openResources(Resources res, int[] ids) {
            if (ids.length == 0 || ids.length > 32) return null;
            InputStream[] streams = new InputStream[ids.length];
            try {
                for (int i = 0; i < ids.length; i++) streams[i] = res.openRawResource(ids[i]);
                return streams;
            } catch (RuntimeException e) {
                for (InputStream stream : streams) {
                    if (stream != null) {
                        try { stream.close(); } catch (IOException ignored) { }
                    }
                }
                throw e;
            }
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i(TAG, "Package information changed, updating dictionaries.");
        getPluginDictionaries(context);
        Log.i(TAG, "Finished updating dictionaries.");
        mIME.toggleLanguage(true, true);
    }

    static private class DictPluginSpecHK
            extends DictPluginSpecBase {

        int[] mRawIds;

        public DictPluginSpecHK(String pkg, int[] ids) {
            mPackageName = pkg;
            mRawIds = ids;
        }

        @Override
        InputStream[] getStreams(Resources res) {
            if (mRawIds == null || mRawIds.length == 0) return null;
            return openResources(res, mRawIds);
        }
    }

    static private class DictPluginSpecSoftKeyboard
            extends DictPluginSpecBase {

        String mAssetName;
        int mResId;

        public DictPluginSpecSoftKeyboard(String pkg, String asset, int resId) {
            mPackageName = pkg;
            mAssetName = asset;
            mResId = resId;
        }

        @Override
        InputStream[] getStreams(Resources res) {
            if (mAssetName == null) {
                if (mResId == 0) return null;
                TypedArray a = res.obtainTypedArray(mResId);
                int[] resIds;
                try {
                    if (a.length() == 0 || a.length() > 32) return null;
                    resIds = new int[a.length()];
                    for (int i = 0; i < a.length(); ++i) {
                        resIds[i] = a.getResourceId(i, 0);
                    }
                } finally {
                    a.recycle();
                }
                return openResources(res, resIds);
            } else {
                try {
                    InputStream in = res.getAssets().open(mAssetName);
                    return new InputStream[]{in};
                } catch (IOException e) {
                    Log.e(TAG, "Dictionary asset loading failure");
                    return null;
                }
            }
        }
    }

    static void getPluginDictionaries(Context context) {
        mPluginDicts.clear();
        PackageManager packageManager = context.getPackageManager();
        getSoftKeyboardDictionaries(packageManager);
        getHKDictionaries(packageManager);
    }

    static BinaryDictionary getDictionary(Context context, String lang) {
        //Log.i(TAG, "Looking for plugin dictionary for lang=" + lang);
        if (lang == null || lang.length() < 2) return null;
        DictPluginSpec spec = mPluginDicts.get(lang);
        if (spec == null) spec = mPluginDicts.get(lang.substring(0, 2));
        if (spec == null) {
            //Log.i(TAG, "No plugin found.");
            return null;
        }
        BinaryDictionary dict = spec.getDict(context);
        Log.i(TAG, "Found plugin dictionary for " + lang + (dict == null ? " is null" : ", size=" + dict.getSize()));
        return dict;
    }
}
