# WebView Intent Browser

A deliberately minimal Android WebView app that provides **only basic webpage display**.

This is **not a real browser**.

## What It Does

- Displays a webpage in a WebView  
- Shows the current URL (read-only)  
- Tapping the URL copies it to the clipboard  
- Supports navigation via links inside webpages  
- Shows a loading indicator  
- Handles external intents and can open other apps  
- Blocks access to blacklisted URLs and exits immediately  
- Optional ad & tracker blocking (domain blocklist)  
- Optional wipe of all browsing data on exit  

## What It Does Not Do

- No address bar  
- No URL editing  
- No tabs, bookmarks, or downloads  
- No standalone browsing  
- No bypass or override for blocked URLs  

## Intent-Only

The app is designed to be launched **only via intents**.  
It loads the provided URL and acts as a simple web viewer.

## Blacklisting

Certain URLs can be **hard-blocked at build time**.

- Matches against URL substrings and prefixes  
- Ignores query parameters  
- Shows a warning toast and quits if blocked  

No UI. No override. No recovery.

## Settings

A gear icon in the top-right of the URL bar opens a small settings dialog:

- **Clear all user data on exit**: wipes cookies, local storage, cache, history, form data and saved HTTP auth when the app exits. Data is also wiped on the next fresh start, in case the app was killed before it could clean up. Off by default.
- **Block ads & trackers**: on by default. Android WebView cannot run browser extensions, so uBlock Origin can't be installed. Instead, on first start the app downloads the [StevenBlack unified hosts list](https://github.com/StevenBlack/hosts) (one of the lists uBlock Origin uses) and blocks sub-resource requests to listed domains. Top-level pages are never blocked. **Update blocklist** downloads a fresh copy.

## Purpose

Built for intentionally restricted or “dumbed-down” devices where full browsers are removed, but essential web functionality (links, login pages, redirects) must still work.

Minimal by design.