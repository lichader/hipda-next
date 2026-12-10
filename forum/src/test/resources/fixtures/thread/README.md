# Thread fixtures

- `thread-real.html`: a real thread page (`viewthread.php`, 12 posts, 3 inline image attachments), captured on 2026-11-28 with the debug response recorder and scrubbed:
  - every user is `user_N` / `2000NN`, including avatar paths, quote headings and "回复 N#" links;
  - each author's sidebar keeps only the author link, dropping profile details (points, dates, online time, titles);
  - post text and signatures are `内容 N`, keeping the markup;
  - links and images to other sites point at `example.invalid`, and attached image file names are `附件 N.jpg`;
  - the title is `主题 1`, the viewing account `test_user`, the token `a1b2c3d4`, and session and Cloudflare codes are zeroed.
- `thread-poll-open-real.html` (a single-choice poll the account can vote in, results shown), `thread-poll-ended-real.html` (an ended multiple-choice poll, at most 2), `thread-poll-hidden-real.html` (an open single-choice public poll whose results show only after voting, with a timer) and `thread-poll-multiple-real.html` (an open multiple-choice poll, at most 9, results after voting, no end): real first pages of poll threads in Discovery, captured on 2026-12-10 and scrubbed the same way, cut after the first post. The first post's author is `user_1` / `200001` with only the author link in the sidebar, its text is `内容 1`, the options are `选项 N` and the title is `主题 1`; the vote counts, percentages, option ids, timer and notes are as the forum had them.
- `thread-synthetic.html` (page 2 of 3) is written by hand from the parser's selectors. It covers every branch the real pages didn't: styles and nested font colors, links, emails and URLs in text, each image kind, span and list attachments, tables, lists, unknown tags, videos, quotes, "回复 N#" links, locked and empty posts, post status and warnings.

In W10a the parser was also compared with the old `HiParserThreadDetail` on 18 raw pages that weren't committed.
