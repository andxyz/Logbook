# `google-g.svg`

The logo of Google for the login button.

- Source: <https://developers.google.com/static/identity/images/signin-assets.zip>, from the page
  <https://developers.google.com/identity/branding-guidelines>
- File in the ZIP: `Android + Web/SVG/Dark/Theme=Dark, Show text=No, Shape=Square, Platform=Android+Web.svg`
- Three edits: the `viewBox` is `10 10 20 20`, the two paths of the button around the logo are gone, and the
  `<div>` with the gradient has `forced-color-adjust:none`. Without it, Windows high contrast replaces the colors of the logo

Google does not allow a change to the size or the color of the logo. Do not redraw it. To update it, download the ZIP
again and make the same three edits.
