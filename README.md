# PowerAuth Push Server

PowerAuth Push Server is an optional application that facilitates sending APNs / FCM messages alongside the [PowerAuth Server](https://github.com/wultra/powerauth-server) installation. It uses PowerAuth Server to obtain information about users, device activation state and to provide extra security features.

## Documentation

For the most recent documentation and tutorials, please visit [PowerAuth Push Server Documentation on GitHub](./docs/Readme.md) or visit [developers.wultra.com](https://developers.wultra.com/docs/develop/powerauth-push-server/).

## Test coverage

Run `mvn test -Pcoverage` to collect JaCoCo coverage locally. Each module's HTML
report is at `target/site/jacoco/index.html`, alongside `jacoco.xml`. Coverage
also activates automatically in GitHub Actions; a regular local `mvn test` run
does not collect coverage.

The **Test with Maven** workflow publishes line and branch coverage for the
modules with tests in the run summary. Totals are calculated from summed
covered/total counters, not averaged module percentages. Metrics with no
applicable code are shown as `N/A`; missing or invalid reports are reported
explicitly, and the summary job fails. No minimum coverage threshold is enforced.

Download the `maven-test-artifacts-<run-id>` artifact from the workflow run to
browse the HTML reports.

# License

All sources are licensed using Apache 2.0 license, you can use them with no restriction. If you are using PowerAuth, please let us know. We will be happy to share and promote your project.
