# Report fixtures

`report-form-real.html` was captured on the forum (the form opened, not sent; formhash `00000000`, the viewing account `testuser` / `100000`). **The reply pages are synthetic**: a report can't be tried, because it would notify real moderators. They are modelled on Discuz! 7's message pages.

What the real form showed (`misc.php?action=report&fid=…&tid=…&pid=…`):
- one form, `id="postform"`, posting by `ajaxpost` to `misc.php?action=report&reportsubmit=yes&infloat=yes`;
- hidden `formhash`, `fid`, `tid`, `pid` and `handlekey=report`;
- the form serves 推荐 and 举报 both: radios `type`, value 1 (推荐, checked) and value 0 (举报). The app sends the radio labelled 举报, else value 0, and never 推荐;
- the reason is `<textarea id="reason" name="reason">`, with no `maxlength`, and no predefined reasons;
- the submit button is `reportsubmit`, value 提交.

What the parser assumes about the replies, which stay to be confirmed: a plain message page shows success in `div.alert_right`, a refusal in `div.alert_error` or `div.alert_info`; an `inajax` reply is `<root><![CDATA[...]]></root>` with the text and a script calling `submithandle_report` on success or `errorhandle_report` on a refusal; a bare message with neither is shown as a refusal.

| File | Page |
| --- | --- |
| `report-form-real.html` | Captured: the report form |
| `report-sent-synthetic.html` | Reply to a report that was accepted |
| `report-refused-synthetic.html` | Reply when the post was reported already |
| `report-too-frequent-synthetic.html` | Reply when reports come too often, as a notice |
