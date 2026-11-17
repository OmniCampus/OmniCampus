## SCRUM-<key> <story or task title>

<!-- Title of the PR: "SCRUM-<key> <story title>". Jira link: https://<site>.atlassian.net/browse/SCRUM-<key> -->

### What changed

<!-- One or two sentences. Which business rules (BR-xx) does it implement? -->

### How it was tested

- [ ] Gherkin scenarios of the story automated with Cucumber
- [ ] Unit tests for the business rules, including boundary values
- [ ] Integration tests for new persistence, endpoints or adapters
- [ ] CI green and quality gate passed

### AI involvement

<!-- Add exactly one label to the PR: ai:none, ai:assisted or ai:generated. -->

Tools used, and for what:

### AI review findings

<!-- Filled in by the human reviewer. One line per finding of the AI reviewer. -->

| Finding | Decision (accepted / rejected) | Reason |
|---|---|---|
| | | |

### Reviewer checklist

- [ ] Does what the story asks, and only that; business rules enforced in the service or domain layer
- [ ] Tests fail if the rule is broken
- [ ] Follows the contributor guidelines
- [ ] No secrets, credentials or personal data
- [ ] Database changes only through new Flyway migrations
- [ ] I can explain this code
