# Security Policy

## Reporting a Vulnerability

We take the security of agentkit-kotlin seriously. If you believe you have found a security vulnerability, please report it to us as described below.

**Please do not report security vulnerabilities through public GitHub issues.**

Instead, please report them via [GitHub Security Advisories](https://github.com/wolf/agentkit-kotlin/security/advisories/new).
If you cannot use GitHub Security Advisories, open a private maintainer contact request through the repository discussions page and ask for a secure reporting channel.

You should receive a response within 48 hours. If for some reason you do not, please follow up via email to ensure we received your original message.

Please include the requested information listed below (as much as you can provide) to help us better understand the nature and scope of the possible issue:

- Type of issue (e.g. buffer overflow, SQL injection, cross-site scripting, etc.)
- Full paths of source file(s) related to the manifestation of the issue
- The location of the affected source code (tag/branch/commit or direct URL)
- Any special configuration required to reproduce the issue
- Step-by-step instructions to reproduce the issue
- Proof-of-concept or exploit code (if possible)
- Impact of the issue, including how an attacker might exploit the issue

This information will help us triage your report more quickly.

## Preferred Languages

We prefer all communications to be in English.

## Policy

We follow the principle of coordinated disclosure. We will work with you to understand and address the issue, and we will coordinate the release of any patches or mitigations.

## Wallet Secret and API Key Safety

This SDK handles sensitive cryptographic material (API key secrets, wallet secrets, JWT tokens). Please pay particular attention to:

- Any logging of secret material (even in debug logs)
- Insecure storage or transmission of keys
- Side-channel attacks on JWT generation
- Memory safety issues around key material in the JVM

## Scope

- All code in the `agentkit-*` modules
- Authentication mechanisms (JWT generation, key handling)
- HTTP client retry and error handling logic
- Example applications

Out of scope: issues that require physical access to the machine, social engineering, or issues in third-party dependencies (report those to the respective projects).
