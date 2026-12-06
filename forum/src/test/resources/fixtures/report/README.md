# Report fixtures

**All files here are synthetic.** No real report page has been captured yet, and a report can't be captured by trying it: it would notify real moderators. They are modelled on Discuz! 7's `misc.php?action=report` (the link on every post, `misc.php?action=report&fid=…&tid=…&pid=…`). They must be replaced by a real capture of the form page, made with the debug build's response recorder (`scripts/forum-captures.sh`, `docs/capturing-forum-pages.md`) by opening the form and backing out without sending. The reply pages can only be captured by a real report, so those stay synthetic unless the owner decides to send one.

What the parser assumes, to confirm against the real page:
- the form's `action` contains `action=report`;
- its hidden inputs (formhash and others) are all sent back;
- the reason is the form's `<textarea name=…>`, maybe with a `maxlength`;
- predefined reasons, if any, are the `<option>`s of a `<select>`, and picking one only fills the text field;
- a named submit button is sent back;
- success is `div.alert_right`, a refusal `div.alert_error` (or a notice in `div.alert_info`).

| File | Page |
| --- | --- |
| `report-form-synthetic.html` | The report form |
| `report-sent-synthetic.html` | Reply to a report that was accepted |
| `report-refused-synthetic.html` | Reply when the post was reported already |
| `report-too-frequent-synthetic.html` | Reply when reports come too often, as a notice |
