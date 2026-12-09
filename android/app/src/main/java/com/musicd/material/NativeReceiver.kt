package com.musicd.material

import android.webkit.JavascriptInterface

/**
 * What Material tells the app (window.NativeReceiver, turned on by the app's query parameters, Server.materialUrl):
 * the player chosen, the toolbar's colours (for the phone's own bars), and the share card to copy (npShare with "C").
 * Called on the WebView's own thread: each hands its news to the activity, which acts on the main thread.
 */
class NativeReceiver(
    private val onPlayer: (String, String) -> Unit,
    private val onColors: (String, String) -> Unit,
    private val onCopy: (String, String) -> Unit,
) {
    @JavascriptInterface fun updatePlayer(id: String?, name: String?) = onPlayer(id.orEmpty(), name.orEmpty())
    @JavascriptInterface fun updatePlayer(id: String?, name: String?, ip: String?) = onPlayer(id.orEmpty(), name.orEmpty())
    @JavascriptInterface fun updateToolbarColors(top: String?, bottom: String?) = onColors(top.orEmpty(), bottom.orEmpty())
    @JavascriptInterface fun npShare(png: String?, name: String?, how: String?) { if (how == "C") onCopy(png.orEmpty(), name.orEmpty()) }
}
