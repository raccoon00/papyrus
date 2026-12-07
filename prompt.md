# Papyrus

Android application.
For studying papers.
Primarily for wide screens of tablets/foldable phones.

## Functional requirements

- Opens PDFs in tabs.
- Yellow text highlight, modifying the original pdf.
  Users should be able to highlight a text via selecting it and clicking on a Highlight
  option in the pop-up menu (it should be the first option, then the copy should follow).
- Auto discover papers on the phone file system.
  If there are multiple copies of the same paper, then the user should be able
  to select which copy to open.
  Save the choice and use this copy by default next time the user opens the paper,
  without asking.
  Add the option to change this choice.
- Auto discover paper title, authors, keywords, links to other works.
  Discover process should start each time the user opens browser and it's progress
  should be displayed on top.
- In the first tab of the app display paper browser.
  - It displays papers one in a row.
  - It displays discovered title, keywords (colored), authors.
  - Title should be full width, multiline.
  - Above the title there should be a small icon for this paper.
    By default the first image from PDF.
    User can change the icon to anything they want.
  - To the right of the icon there is a list of keywords, colored, small text.
  - Below the list of keywords there is a list of authors, gray color, small text.
  - Above the list of papers there is a search bar, that allows to search by name,
    keywords, authors.
  - Papers should be sorted recent accessed/newly discovered first.
- Make clicking on a reference display a pop-up with the reference list entry.
- View position, zoom, etc should be saved. If it is closed or the app is closed
  it should be preserved.
- Open tabs should be saved between relaunches of the app.
- Zoom should be supported.
  Scrolling should not work horizontally.
  Users should be able to zoom/pan the view with two fingers.
- Change References list entries into links
  - They be displayed as links in the pop-up too.
  - If the paper already exists in the phone memory and it is discovered
    by the app already, then open it in the new tab.
  - Try to find the entry in arxiv/scihub.
    If the paper exists there show a user an option to download it,
    when downloaded it should be automatically added to the browser.
    After the download is completed it should be automatically opened in
    the other tab.
  - A browser search for this paper as a fallback.

## Things that I'm not sure are possible on android

- Automatically move and rename discovered/downloaded papers into the specified
  directory.
- The option to compress and share this directory.
