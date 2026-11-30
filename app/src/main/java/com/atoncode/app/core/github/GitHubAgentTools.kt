package com.atoncode.app.core.github

import com.atoncode.app.core.agent.AgentExecutionContext
import com.atoncode.app.core.agent.AgentToolResult
import com.atoncode.app.core.agent.FileDiffSummary
import com.atoncode.app.core.github.GitHubToolRegistry.Companion.boolProp
import com.atoncode.app.core.github.GitHubToolRegistry.Companion.intProp
import com.atoncode.app.core.github.GitHubToolRegistry.Companion.schema
import com.atoncode.app.core.github.GitHubToolRegistry.Companion.strArrayProp
import com.atoncode.app.core.github.GitHubToolRegistry.Companion.strProp
import com.atoncode.app.core.github.GitHubToolRegistry.Companion.wrapUntrusted
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Full suite of GitHub AI Agent tools (63 tools) covering repositories, files, branches, commits,
 * sync, pull requests, issues, Actions workflows, releases/tags, gists, webhooks, and repo settings.
 */
object GitHubAgentTools {

    fun readRepoAndFileTools(gh: GitHubRepository): List<GitHubAgentTool> = listOf(
        ghTool(
            name = "github_list_repos",
            description = "List GitHub repositories accessible to the connected account (supports filter ALL/OWNER/PRIVATE/PUBLIC/ORGS/RECENT).",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("filter" to strProp("ALL, OWNER, PRIVATE, PUBLIC, ORGS, or RECENT"), "page" to intProp("1-based page number"))),
            target = { args -> listOfNotNull(args.str("filter").ifBlank { "ALL" }) },
            summarize = { args -> "List GitHub repos (${args.str("filter").ifBlank { "ALL" }})" }
        ) { args, _ ->
            val filter = runCatching { GitHubRepoFilter.valueOf(args.str("filter").uppercase()) }.getOrDefault(GitHubRepoFilter.ALL)
            val page = args.intVal("page") ?: 1
            val res = gh.repositoryManager.listRepositories(filter, page).getOrThrow()
            val text = res.items.joinToString("\n") {
                "- ${it.fullName} [${if (it.isPrivate) "private" else "public"}] default=${it.defaultBranch} push=${it.canPush} admin=${it.canAdmin} :: ${it.description.take(90)}"
            }.ifBlank { "No repositories found." }
            ok(name, "Listed ${res.items.size} repositories", text)
        },

        ghTool(
            name = "github_search_repos",
            description = "Search GitHub repositories by keyword/topic/qualifier.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("query" to strProp("Search query"), "page" to intProp("Page number")), listOf("query")),
            validate = { args -> requireNonBlank(args, "query") },
            target = { args -> listOf(args.str("query")) },
            summarize = { args -> "Search GitHub repos for '${args.str("query")}'" }
        ) { args, _ ->
            val res = gh.repositoryManager.searchRepositories(args.str("query"), args.intVal("page") ?: 1).getOrThrow()
            val text = res.items.joinToString("\n") { "- ${it.fullName} (★${it.stargazersCount}) :: ${it.description.take(90)}" }.ifBlank { "No matches." }
            ok(name, "Found ${res.items.size} repositories", text)
        },

        ghTool(
            name = "github_get_repo_details",
            description = "Inspect metadata, default branch, topics, issues count, and permissions for a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Repo owner"), "repo" to strProp("Repo name")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "Inspect repo ${repoRef(args)}" }
        ) { args, _ ->
            val r = gh.repositoryManager.getRepositoryDetails(args.str("owner"), args.str("repo")).getOrThrow()
            val text = "Repository: ${r.fullName}\nVisibility: ${if (r.isPrivate) "private" else "public"}\nDefault Branch: ${r.defaultBranch}\nLanguage: ${r.language}\nStars: ${r.stargazersCount} Forks: ${r.forksCount} Open Issues: ${r.openIssuesCount}\nPermissions: pull=${r.canPull}, push=${r.canPush}, admin=${r.canAdmin}\nTopics: ${r.topics.joinToString(", ")}\n${wrapUntrusted("repo_description", r.description)}"
            ok(name, "Fetched ${r.fullName}", text, target = r.fullName)
        },

        ghTool(
            name = "github_list_files",
            description = "List files and subdirectories at a path in a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Repo owner"), "repo" to strProp("Repo name"), "path" to strProp("Directory path (empty for root)"), "branch" to strProp("Branch or commit ref")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf("${repoRef(args)}/${args.str("path")}") },
            summarize = { args -> "List GitHub files at ${repoRef(args)}/${args.str("path")}" }
        ) { args, _ ->
            val items = gh.fileManager.listDirectory(args.str("owner"), args.str("repo"), args.str("path"), args.str("branch").ifBlank { null }).getOrThrow()
            val text = items.joinToString("\n") { "[${it.type}] ${it.path} (${it.size} bytes, sha=${it.sha.take(7)})" }.ifBlank { "(empty directory)" }
            ok(name, "Listed ${items.size} entries", text, target = args.str("path"))
        },

        ghTool(
            name = "github_read_file",
            description = "Read UTF-8 text content and exact blob SHA of a file from a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "path" to strProp("File path"), "branch" to strProp("Branch or ref")), listOf("owner", "repo", "path")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("path").isNotBlank()) { "path is required" } } },
            target = { args -> listOf("${repoRef(args)}/${args.str("path")}") },
            summarize = { args -> "Read GitHub file ${repoRef(args)}/${args.str("path")}" }
        ) { args, _ ->
            val file = gh.fileManager.readFile(args.str("owner"), args.str("repo"), args.str("path"), args.str("branch").ifBlank { null }).getOrThrow()
            val text = when {
                file.isBinary -> "Binary file (${file.sizeBytes} bytes, sha=${file.sha}); text preview skipped."
                file.isTooLargeForPreview -> "File exceeds 512KB preview limit (${file.sizeBytes} bytes, sha=${file.sha})."
                else -> "Path: ${file.path} | SHA: ${file.sha} | Size: ${file.sizeBytes} bytes\n${wrapUntrusted(file.path, file.content)}"
            }
            ok(name, "Read ${file.path}", text, target = file.path)
        },

        ghTool(
            name = "github_search_code",
            description = "Search code or file paths inside a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "query" to strProp("Search term"), "branch" to strProp("Fallback branch for tree match")), listOf("owner", "repo", "query")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("query").isNotBlank()) { "query required" } } },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "Search code '${args.str("query")}' in ${repoRef(args)}" }
        ) { args, _ ->
            val hits = gh.fileManager.searchCode(args.str("owner"), args.str("repo"), args.str("query"), args.str("branch").ifBlank { null }).getOrThrow()
            val text = hits.joinToString("\n") { "- ${it.path} (sha=${it.sha.take(7)})" }.ifBlank { "No matching files." }
            ok(name, "Found ${hits.size} code search matches", text)
        },

        ghTool(
            name = "github_list_branches",
            description = "List branches and HEAD commit SHAs of a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List branches of ${repoRef(args)}" }
        ) { args, _ ->
            val branches = gh.branchManager.listBranches(args.str("owner"), args.str("repo")).getOrThrow().items
            val text = branches.joinToString("\n") { "- ${it.name} [${it.commitSha.take(7)}]${if (it.isProtected) " [protected]" else ""}" }
            ok(name, "Listed ${branches.size} branches", text)
        },

        ghTool(
            name = "github_list_commits",
            description = "List recent commits for a GitHub repository/branch.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "branch" to strProp("Optional branch"), "page" to intProp("Page")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List commits of ${repoRef(args)}" }
        ) { args, _ ->
            val commits = gh.commitManager.listCommits(args.str("owner"), args.str("repo"), args.str("branch").ifBlank { null }, args.intVal("page") ?: 1).getOrThrow().items
            val text = commits.joinToString("\n") { "${it.shortSha} | ${it.authorName} | ${it.authoredAtIso}\n  ${it.message.lineSequence().firstOrNull().orEmpty()}" }
            ok(name, "Listed ${commits.size} commits", wrapUntrusted("commits", text))
        },

        ghTool(
            name = "github_get_commit_diff",
            description = "Inspect detailed commit metadata, additions/deletions, and changed file patches for a SHA.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "sha" to strProp("Commit SHA")), listOf("owner", "repo", "sha")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("sha").isNotBlank()) { "sha required" } } },
            target = { args -> listOf("${repoRef(args)}@${args.str("sha")}") },
            summarize = { args -> "Inspect commit ${args.str("sha").take(7)} in ${repoRef(args)}" }
        ) { args, _ ->
            val d = gh.commitManager.getCommitDetails(args.str("owner"), args.str("repo"), args.str("sha")).getOrThrow()
            val filesText = d.files.joinToString("\n\n") { f -> "### ${f.filename} (${f.status}, +${f.additions}/-${f.deletions})\n${f.patch.take(2000)}" }
            ok(name, "Commit ${d.summary.shortSha}: +${d.additions}/-${d.deletions}", wrapUntrusted("commit_diff", "${d.summary.message}\n\n$filesText"))
        },

        ghTool(
            name = "github_compare_branches",
            description = "Compare two GitHub branches (ahead/behind counts, commits, and changed files).",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "baseBranch" to strProp("Base branch"), "headBranch" to strProp("Head branch")), listOf("owner", "repo", "baseBranch", "headBranch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("baseBranch").isNotBlank() && args.str("headBranch").isNotBlank()) { "baseBranch and headBranch required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("baseBranch")}...${args.str("headBranch")}") },
            summarize = { args -> "Compare ${args.str("baseBranch")}...${args.str("headBranch")}" }
        ) { args, _ ->
            val c = gh.commitManager.compareBranches(args.str("owner"), args.str("repo"), args.str("baseBranch"), args.str("headBranch")).getOrThrow()
            val text = "Status: ${c.status} | aheadBy=${c.aheadBy} | behindBy=${c.behindBy} | totalCommits=${c.totalCommits}\nFiles:\n" +
                c.files.joinToString("\n") { "- ${it.filename} (${it.status}, +${it.additions}/-${it.deletions})" }
            ok(name, "Compared ${c.baseBranch}...${c.headBranch}", wrapUntrusted("branch_compare", text))
        },

        ghTool(
            name = "github_get_file_history",
            description = "Get commit history for a specific file in a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "path" to strProp("File path"), "branch" to strProp("Optional branch")), listOf("owner", "repo", "path")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("path").isNotBlank()) { "path required" } } },
            target = { args -> listOf("${repoRef(args)}/${args.str("path")}") },
            summarize = { args -> "Get commit history for ${args.str("path")}" }
        ) { args, _ ->
            val history = gh.fileManager.getFileCommitHistory(args.str("owner"), args.str("repo"), args.str("path"), args.str("branch").ifBlank { null }).getOrThrow()
            val text = history.joinToString("\n") { "${it.shortSha} | ${it.authorName} | ${it.authoredAtIso} | ${it.message.lineSequence().firstOrNull().orEmpty()}" }
            ok(name, "${history.size} commits for ${args.str("path")}", wrapUntrusted("file_history", text))
        },

        ghTool(
            name = "github_list_collaborators",
            description = "List collaborators and their permission levels on a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List collaborators on ${repoRef(args)}" }
        ) { args, _ ->
            val collabs = gh.repositoryManager.listCollaborators(args.str("owner"), args.str("repo")).getOrThrow()
            val text = collabs.joinToString("\n") { "- @${it.login} (${it.roleName})" }.ifBlank { "No collaborators." }
            ok(name, "Listed ${collabs.size} collaborators", wrapUntrusted("collaborators", text))
        },

        ghTool(
            name = "github_get_branch_protection",
            description = "Inspect branch protection rules, required reviews, and status checks.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "branch" to strProp("Branch name")), listOf("owner", "repo", "branch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("branch").isNotBlank()) { "branch required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branch")}") },
            summarize = { args -> "Inspect branch protection for ${args.str("branch")} on ${repoRef(args)}" }
        ) { args, _ ->
            val bp = gh.repositoryManager.getBranchProtection(args.str("owner"), args.str("repo"), args.str("branch")).getOrThrow()
            val text = "Branch: ${bp.branch}\nProtected: ${bp.enabled}\nRequired PR Reviews: ${bp.requirePullRequestReviews} (min=${bp.requiredApprovingReviewCount})\nStatus Checks Required: ${bp.requireStatusChecks} | Enforce Admins: ${bp.enforceAdmins}\nSummary: ${bp.summary}"
            ok(name, "Branch protection for ${bp.branch}", text)
        }
    )

    fun readPrIssueActionsReleaseTools(gh: GitHubRepository, includeGists: Boolean): List<GitHubAgentTool> = buildList {
        add(ghTool(
            name = "github_list_pull_requests",
            description = "List pull requests in a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "state" to strProp("open, closed, or all")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List PRs in ${repoRef(args)}" }
        ) { args, _ ->
            val st = runCatching { PullRequestStateFilter.valueOf(args.str("state").uppercase()) }.getOrDefault(PullRequestStateFilter.OPEN)
            val prs = gh.pullRequestManager.listPullRequests(args.str("owner"), args.str("repo"), st).getOrThrow().items
            val text = prs.joinToString("\n") { "#${it.number} [${it.state}] ${it.title} (${it.headBranch} -> ${it.baseBranch}) by @${it.authorLogin}" }.ifBlank { "No pull requests." }
            ok(name, "Listed ${prs.size} PRs", wrapUntrusted("pull_requests", text))
        })

        add(ghTool(
            name = "github_get_pull_request",
            description = "Inspect detailed Pull Request metadata, changed files, and comments.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "Valid PR number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Inspect PR #${args.intVal("number")} in ${repoRef(args)}" }
        ) { args, _ ->
            val n = args.intVal("number")!!
            val pr = gh.pullRequestManager.getPullRequestDetails(args.str("owner"), args.str("repo"), n).getOrThrow()
            val files = gh.pullRequestManager.listPullRequestFiles(args.str("owner"), args.str("repo"), n).getOrElse { emptyList() }
            val text = "PR #${pr.number}: ${pr.title}\nState: ${pr.state} | Merged=${pr.isMerged} | Mergeable=${pr.mergeable} (${pr.mergeableState})\n${pr.headBranch} -> ${pr.baseBranch} | +${pr.additions}/-${pr.deletions} across ${pr.changedFilesCount} files\nBody:\n${pr.body}\nFiles:\n${files.joinToString("\n") { "- ${it.filename} (${it.status})" }}"
            ok(name, "PR #${pr.number} inspected", wrapUntrusted("pr_details", text))
        })

        add(ghTool(
            name = "github_get_pr_files",
            description = "List modified files, patch diffs, and change statistics for a Pull Request.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "Valid PR number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}:files") },
            summarize = { args -> "List files for PR #${args.intVal("number")} in ${repoRef(args)}" }
        ) { args, _ ->
            val n = args.intVal("number")!!
            val files = gh.pullRequestManager.listPullRequestFiles(args.str("owner"), args.str("repo"), n).getOrThrow()
            val text = files.joinToString("\n") { "- ${it.filename} (${it.status}, +${it.additions}/-${it.deletions})\n${it.patch.take(400)}" }.ifBlank { "No changed files." }
            ok(name, "Listed ${files.size} files for PR #$n", wrapUntrusted("pr_files", text))
        })

        add(ghTool(
            name = "github_get_pr_commits",
            description = "List individual commits included in a Pull Request.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "Valid PR number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}:commits") },
            summarize = { args -> "List commits for PR #${args.intVal("number")} in ${repoRef(args)}" }
        ) { args, _ ->
            val n = args.intVal("number")!!
            val commits = gh.pullRequestManager.listPullRequestCommits(args.str("owner"), args.str("repo"), n).getOrThrow()
            val text = commits.joinToString("\n") { "${it.shortSha} | ${it.authorName} | ${it.authoredAtIso} | ${it.message.lineSequence().firstOrNull().orEmpty()}" }.ifBlank { "No commits." }
            ok(name, "Listed ${commits.size} commits for PR #$n", wrapUntrusted("pr_commits", text))
        })

        add(ghTool(
            name = "github_list_pr_comments",
            description = "List conversation and inline review comments on a Pull Request.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "Valid PR number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}:comments") },
            summarize = { args -> "List comments on PR #${args.intVal("number")}" }
        ) { args, _ ->
            val n = args.intVal("number")!!
            val issueComments = gh.pullRequestManager.listPullRequestComments(args.str("owner"), args.str("repo"), n).getOrThrow()
            val reviewComments = gh.pullRequestManager.listReviewComments(args.str("owner"), args.str("repo"), n).getOrElse { emptyList() }
            val text = buildString {
                appendLine("Issue Comments (${issueComments.size}):")
                issueComments.forEach { appendLine("- @${it.authorLogin}: ${it.body}") }
                appendLine("\nReview Comments (${reviewComments.size}):")
                reviewComments.forEach { appendLine("- @${it.authorLogin} [${it.path ?: "general"}:${it.line ?: 0}]: ${it.body}") }
            }
            ok(name, "PR #$n comments (${issueComments.size + reviewComments.size})", wrapUntrusted("pr_comments", text))
        })

        add(ghTool(
            name = "github_list_issues",
            description = "List or search GitHub issues in a repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "state" to strProp("open, closed, or all"), "query" to strProp("Optional search query")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List issues in ${repoRef(args)}" }
        ) { args, _ ->
            val st = runCatching { IssueStateFilter.valueOf(args.str("state").uppercase()) }.getOrDefault(IssueStateFilter.OPEN)
            val q = args.str("query")
            val issues = if (q.isNotBlank()) {
                gh.issuesManager.searchIssues(args.str("owner"), args.str("repo"), q, st).getOrThrow().items
            } else {
                gh.issuesManager.listIssues(args.str("owner"), args.str("repo"), st).getOrThrow().items
            }
            val text = issues.joinToString("\n") { "#${it.number} [${it.state}] ${it.title} labels=[${it.labels.joinToString(",")}]" }.ifBlank { "No issues." }
            ok(name, "Listed ${issues.size} issues", wrapUntrusted("issues", text))
        })

        add(ghTool(
            name = "github_get_issue",
            description = "Get issue details and comments.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("Issue number")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "Issue number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Inspect issue #${args.intVal("number")}" }
        ) { args, _ ->
            val n = args.intVal("number")!!
            val issue = gh.issuesManager.getIssueDetails(args.str("owner"), args.str("repo"), n).getOrThrow()
            val comments = gh.issuesManager.listIssueComments(args.str("owner"), args.str("repo"), n).getOrElse { emptyList() }
            val text = "#${issue.number} [${issue.state}] ${issue.title}\nBy @${issue.authorLogin} | Labels: ${issue.labels.joinToString(", ")}\n\n${issue.body}\n\nComments (${comments.size}):\n" +
                comments.joinToString("\n") { "- @${it.authorLogin}: ${it.body}" }
            ok(name, "Issue #${issue.number} loaded", wrapUntrusted("issue_detail", text))
        })

        add(ghTool(
            name = "github_list_workflows",
            description = "List GitHub Actions workflows defined in a repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List workflows in ${repoRef(args)}" }
        ) { args, _ ->
            val wfs = gh.actionsManager.listWorkflows(args.str("owner"), args.str("repo")).getOrThrow()
            val text = wfs.joinToString("\n") { "id=${it.id} | ${it.name} | ${it.path} | state=${it.state}" }.ifBlank { "No workflows." }
            ok(name, "Listed ${wfs.size} workflows", text)
        })

        add(ghTool(
            name = "github_list_workflow_runs",
            description = "List recent GitHub Actions workflow runs.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "workflowId" to intProp("Optional workflow ID")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List workflow runs in ${repoRef(args)}" }
        ) { args, _ ->
            val runs = gh.actionsManager.listWorkflowRuns(args.str("owner"), args.str("repo"), args.longVal("workflowId")).getOrThrow().items
            val text = runs.joinToString("\n") { "run=${it.id} (#${it.runNumber}) | ${it.name} | status=${it.status} conclusion=${it.conclusion ?: "pending"} branch=${it.headBranch}" }.ifBlank { "No workflow runs." }
            ok(name, "Listed ${runs.size} runs", text)
        })

        add(ghTool(
            name = "github_get_workflow_run",
            description = "Inspect metadata, status, conclusion, and head commit for a specific GitHub Actions run.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "runId" to intProp("Workflow run ID")), listOf("owner", "repo", "runId")),
            validate = { args -> requireRepo(args).mapCatching { require((args.longVal("runId") ?: 0L) > 0L) { "Valid runId required" } } },
            target = { args -> listOf("${repoRef(args)}/runs/${args.longVal("runId")}") },
            summarize = { args -> "Inspect Actions run ${args.longVal("runId")}" }
        ) { args, _ ->
            val run = gh.actionsManager.getWorkflowRun(args.str("owner"), args.str("repo"), args.longVal("runId")!!).getOrThrow()
            val text = "Run #${run.runNumber} (id=${run.id}): ${run.name}\nStatus: ${run.status} | Conclusion: ${run.conclusion ?: "pending"}\nBranch: ${run.headBranch} | SHA: ${run.headSha} | Event: ${run.event}\nURL: ${run.htmlUrl}"
            ok(name, "Run ${run.id}: ${run.status}", text)
        })

        add(ghTool(
            name = "github_get_workflow_logs",
            description = "Download and inspect extracted logs and job statuses for a GitHub Actions workflow run.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "runId" to intProp("Workflow run ID")), listOf("owner", "repo", "runId")),
            validate = { args -> requireRepo(args).mapCatching { require((args.longVal("runId") ?: 0L) > 0L) { "Valid runId required" } } },
            target = { args -> listOf("${repoRef(args)}/runs/${args.longVal("runId")}") },
            summarize = { args -> "Fetch Actions logs for run ${args.longVal("runId")}" }
        ) { args, _ ->
            val runId = args.longVal("runId")!!
            val jobs = gh.actionsManager.listRunJobs(args.str("owner"), args.str("repo"), runId).getOrElse { emptyList() }
            val bundle = gh.actionsManager.getWorkflowRunLogs(args.str("owner"), args.str("repo"), runId).getOrThrow()
            val jobsText = jobs.joinToString("\n") { j -> "Job ${j.name}: ${j.status} (${j.conclusion ?: "running"})" }
            val logsText = bundle.expiredOrUnavailableReason ?: bundle.entries.joinToString("\n\n") { "=== ${it.fileName} ===\n${it.content}" }.ifBlank { "Empty log archive." }
            ok(name, "Fetched logs for run $runId", wrapUntrusted("workflow_logs", "$jobsText\n\n$logsText"))
        })

        add(ghTool(
            name = "github_list_releases",
            description = "List releases and attached assets in a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List releases in ${repoRef(args)}" }
        ) { args, _ ->
            val rels = gh.releaseManager.listReleases(args.str("owner"), args.str("repo")).getOrThrow().items
            val text = rels.joinToString("\n") { "${it.tagName} (${it.name}) id=${it.id} assets=${it.assets.size}" }.ifBlank { "No releases." }
            ok(name, "Listed ${rels.size} releases", wrapUntrusted("releases", text))
        })

        add(ghTool(
            name = "github_list_tags",
            description = "List Git tags in a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "List tags in ${repoRef(args)}" }
        ) { args, _ ->
            val tags = gh.releaseManager.listTags(args.str("owner"), args.str("repo")).getOrThrow().items
            val text = tags.joinToString("\n") { "${it.name} -> ${it.commitSha.take(7)}" }.ifBlank { "No tags." }
            ok(name, "Listed ${tags.size} tags", text)
        })

        add(ghTool(
            name = "github_get_release",
            description = "Inspect details, release notes, and binary assets for a release by ID.",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "releaseId" to intProp("Release ID")), listOf("owner", "repo", "releaseId")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("releaseId") ?: 0) > 0) { "Valid releaseId required" } } },
            target = { args -> listOf("${repoRef(args)}:release:${args.intVal("releaseId")}") },
            summarize = { args -> "Inspect release #${args.intVal("releaseId")} in ${repoRef(args)}" }
        ) { args, _ ->
            val r = gh.releaseManager.getRelease(args.str("owner"), args.str("repo"), args.intVal("releaseId")!!.toLong()).getOrThrow()
            val text = "Release: ${r.name} (${r.tagName})\nDraft: ${r.isDraft} | PreRelease: ${r.isPrerelease}\nPublished: ${r.publishedAtIso}\nNotes:\n${r.body}\nAssets:\n${r.assets.joinToString("\n") { "- ${it.name} (${it.sizeBytes} bytes, downloads=${it.downloadCount})" }}"
            ok(name, "Release ${r.tagName}", wrapUntrusted("release_details", text))
        })

        if (includeGists) {
            add(ghTool(
                name = "github_list_gists",
                description = "List GitHub Gists owned by the authenticated user.",
                category = GitHubOperationCategory.GITHUB_READ,
                schema = schema(mapOf("page" to intProp("Page number"))),
                target = { listOf("gists") },
                summarize = { "List GitHub Gists" }
            ) { args, _ ->
                val gists = gh.gistManager.listGists(args.intVal("page") ?: 1).getOrThrow().items
                val text = gists.joinToString("\n") { "${it.id} [${if (it.isPublic) "public" else "secret"}] ${it.description} (${it.files.joinToString(",") { f -> f.filename }})" }.ifBlank { "No gists." }
                ok(name, "Listed ${gists.size} gists", wrapUntrusted("gists", text))
            })

            add(ghTool(
                name = "github_get_gist",
                description = "Read files and content of a specific GitHub Gist by ID.",
                category = GitHubOperationCategory.GITHUB_READ,
                schema = schema(mapOf("gistId" to strProp("Gist ID")), listOf("gistId")),
                validate = { args -> requireNonBlank(args, "gistId") },
                target = { args -> listOf("gist:${args.str("gistId")}") },
                summarize = { args -> "Get Gist ${args.str("gistId")}" }
            ) { args, _ ->
                val g = gh.gistManager.getGist(args.str("gistId")).getOrThrow()
                val filesText = g.files.joinToString("\n\n") { "--- ${it.filename} (${it.sizeBytes} bytes) ---\n${it.content}" }
                ok(name, "Gist ${g.id} (${g.files.size} files)", wrapUntrusted("gist_content", filesText))
            })
        }
    }

    fun writeFileBranchCommitTools(gh: GitHubRepository): List<GitHubAgentTool> = listOf(
        ghTool(
            name = "github_create_file",
            description = "Create a new file on a GitHub repository branch (fails if file already exists).",
            category = GitHubOperationCategory.GITHUB_FILE_WRITE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "path" to strProp("File path"), "content" to strProp("File UTF-8 content"), "message" to strProp("Commit message"), "branch" to strProp("Target branch")), listOf("owner", "repo", "path", "content", "message", "branch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("path").isNotBlank() && args.str("message").isNotBlank() && args.str("branch").isNotBlank()) { "path, message, and branch are required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branch")}/${args.str("path")}") },
            summarize = { args -> "Create ${args.str("path")} on ${repoRef(args)}@${args.str("branch")}" },
            preview = { args ->
                val text = args["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
                FileDiffSummary(
                    filePath = args.str("path"),
                    operationType = "CREATE",
                    addedLines = text.lines().size,
                    removedLines = 0,
                    modifiedLines = 0,
                    unifiedDiff = "--- /dev/null\n+++ b/${args.str("path")}\n+ New GitHub file on ${args.str("branch")}",
                    beforePreview = null,
                    afterPreview = text.take(1200),
                    beforeHash = null,
                    afterHash = null
                )
            }
        ) { args, _ ->
            val c = gh.fileManager.createOrUpdateFile(args.str("owner"), args.str("repo"), args.str("path"), args["content"]?.jsonPrimitive?.contentOrNull.orEmpty(), args.str("message"), args.str("branch"), createOnly = true).getOrThrow()
            ok(name, "Created ${args.str("path")} (${c.shortSha})", "Commit ${c.sha}: ${c.message}", target = args.str("path"))
        },

        ghTool(
            name = "github_update_file",
            description = "Update an existing file on GitHub using remote SHA check to prevent conflicts.",
            category = GitHubOperationCategory.GITHUB_FILE_WRITE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "path" to strProp("File path"), "content" to strProp("Updated content"), "message" to strProp("Commit message"), "branch" to strProp("Target branch"), "sha" to strProp("Optional expected blob SHA")), listOf("owner", "repo", "path", "content", "message", "branch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("path").isNotBlank() && args.str("message").isNotBlank() && args.str("branch").isNotBlank()) { "path, message, and branch are required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branch")}/${args.str("path")}") },
            summarize = { args -> "Update ${args.str("path")} on ${repoRef(args)}@${args.str("branch")}" },
            preview = { args ->
                val text = args["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
                FileDiffSummary(
                    filePath = args.str("path"),
                    operationType = "EDIT",
                    addedLines = text.lines().size,
                    removedLines = 0,
                    modifiedLines = 0,
                    unifiedDiff = "--- a/${args.str("path")}\n+++ b/${args.str("path")}\nUpdate GitHub file on ${args.str("branch")}",
                    beforePreview = null,
                    afterPreview = text.take(1200),
                    beforeHash = null,
                    afterHash = null
                )
            }
        ) { args, _ ->
            val c = gh.fileManager.createOrUpdateFile(args.str("owner"), args.str("repo"), args.str("path"), args["content"]?.jsonPrimitive?.contentOrNull.orEmpty(), args.str("message"), args.str("branch"), expectedSha = args.str("sha").ifBlank { null }, createOnly = false).getOrThrow()
            ok(name, "Updated ${args.str("path")} (${c.shortSha})", "Commit ${c.sha}: ${c.message}", target = args.str("path"))
        },

        ghTool(
            name = "github_delete_file",
            description = "Delete a file from a GitHub repository branch (requires explicit confirmation).",
            category = GitHubOperationCategory.GITHUB_FILE_DELETE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "path" to strProp("File path"), "message" to strProp("Commit message"), "branch" to strProp("Target branch"), "sha" to strProp("Optional expected blob SHA")), listOf("owner", "repo", "path", "message", "branch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("path").isNotBlank() && args.str("message").isNotBlank() && args.str("branch").isNotBlank()) { "path, message, and branch are required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branch")}/${args.str("path")}") },
            summarize = { args -> "DELETE ${args.str("path")} on ${repoRef(args)}@${args.str("branch")}" }
        ) { args, _ ->
            val c = gh.fileManager.deleteFile(args.str("owner"), args.str("repo"), args.str("path"), args.str("message"), args.str("branch"), expectedSha = args.str("sha").ifBlank { null }).getOrThrow()
            ok(name, "Deleted ${args.str("path")}", "Commit ${c.sha}", target = args.str("path"))
        },

        ghTool(
            name = "github_rename_file",
            description = "Safely rename or move a file in a GitHub repository using atomic Git tree update.",
            category = GitHubOperationCategory.GITHUB_FILE_WRITE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "oldPath" to strProp("Current path"), "newPath" to strProp("New path"), "branch" to strProp("Target branch"), "message" to strProp("Optional commit message")), listOf("owner", "repo", "oldPath", "newPath", "branch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("oldPath").isNotBlank() && args.str("newPath").isNotBlank() && args.str("branch").isNotBlank()) { "oldPath, newPath, and branch required" } } },
            target = { args -> listOf("${args.str("oldPath")} -> ${args.str("newPath")}") },
            summarize = { args -> "Rename ${args.str("oldPath")} to ${args.str("newPath")} on ${args.str("branch")}" }
        ) { args, _ ->
            val msg = args.str("message").ifBlank { "Rename ${args.str("oldPath")} to ${args.str("newPath")}" }
            val c = gh.fileManager.renameFile(args.str("owner"), args.str("repo"), args.str("oldPath"), args.str("newPath"), args.str("branch"), msg).getOrThrow()
            ok(name, "Renamed ${args.str("oldPath")} -> ${args.str("newPath")} (${c.shortSha})", "Commit ${c.sha}")
        },

        ghTool(
            name = "github_create_branch",
            description = "Create a new branch on GitHub from an existing branch or commit SHA.",
            category = GitHubOperationCategory.GITHUB_BRANCH_MANAGEMENT,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "branchName" to strProp("New branch name"), "fromRef" to strProp("Source branch name or 40-char SHA")), listOf("owner", "repo", "branchName", "fromRef")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("branchName").isNotBlank() && args.str("fromRef").isNotBlank()) { "branchName and fromRef required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branchName")}") },
            summarize = { args -> "Create branch '${args.str("branchName")}' from '${args.str("fromRef")}'" }
        ) { args, _ ->
            val br = gh.branchManager.createBranch(args.str("owner"), args.str("repo"), args.str("branchName"), args.str("fromRef")).getOrThrow()
            ok(name, "Created branch ${br.name} at ${br.commitSha.take(7)}", "Branch ${br.name} -> ${br.commitSha}")
        },

        ghTool(
            name = "github_delete_branch",
            description = "Delete a branch on GitHub (requires explicit approval).",
            category = GitHubOperationCategory.GITHUB_BRANCH_MANAGEMENT,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "branchName" to strProp("Branch to delete")), listOf("owner", "repo", "branchName")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("branchName").isNotBlank()) { "branchName required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branchName")}") },
            summarize = { args -> "DELETE branch '${args.str("branchName")}' on ${repoRef(args)}" }
        ) { args, _ ->
            gh.branchManager.deleteBranch(args.str("owner"), args.str("repo"), args.str("branchName")).getOrThrow()
            ok(name, "Deleted branch ${args.str("branchName")}", "Deleted refs/heads/${args.str("branchName")}")
        },

        ghTool(
            name = "github_commit_changes",
            description = "Create an atomic multi-file commit via GitHub Git Data API on a branch.",
            category = GitHubOperationCategory.GITHUB_COMMIT,
            schema = schema(
                mapOf(
                    "owner" to strProp("Owner"),
                    "repo" to strProp("Repo"),
                    "branch" to strProp("Target branch"),
                    "message" to strProp("Commit message"),
                    "files" to JsonObject(
                        mapOf(
                            "type" to JsonPrimitive("array"),
                            "description" to JsonPrimitive("List of {path, content, delete} entries"),
                            "items" to JsonObject(mapOf("type" to JsonPrimitive("object")))
                        )
                    )
                ),
                listOf("owner", "repo", "branch", "message", "files")
            ),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("branch").isNotBlank() && args.str("message").isNotBlank() && (args["files"] as? JsonArray)?.isNotEmpty() == true) { "branch, message, and files array required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branch")}") },
            summarize = { args -> "Atomic Git Data API commit to ${repoRef(args)}@${args.str("branch")}" }
        ) { args, _ ->
            val changes = (args["files"] as? JsonArray).orEmpty().map { el ->
                val o = el.jsonObject
                GitHubCommitInputFile(
                    path = o["path"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    content = o["content"]?.jsonPrimitive?.contentOrNull,
                    delete = o["delete"]?.jsonPrimitive?.contentOrNull == "true" || o.boolVal("delete") == true
                )
            }
            val commit = gh.commitManager.commitAndPushMultiFile(args.str("owner"), args.str("repo"), args.str("branch"), args.str("message"), changes).getOrThrow()
            ok(name, "Committed ${changes.size} file(s) -> ${commit.shortSha}", "Commit ${commit.sha}: ${commit.message}")
        },

        ghTool(
            name = "github_push_changes",
            description = "Push modified/added/deleted files from the linked local workspace snapshot (.aton-github-sync.json) to GitHub.",
            category = GitHubOperationCategory.GITHUB_PUSH,
            schema = schema(mapOf("message" to strProp("Commit message for pushed changes")), listOf("message")),
            validate = { args -> requireNonBlank(args, "message") },
            target = { listOf(".aton-github-sync.json") },
            summarize = { args -> "Push workspace changes to GitHub: '${args.str("message")}'" }
        ) { args, context ->
            val storage = context.storage ?: error("No active ATON CODE project workspace attached.")
            val commit = gh.commitManager.pushWorkspaceChangesToGitHub(storage, args.str("message")).getOrThrow()
            ok(name, "Pushed workspace commit ${commit.shortSha}", "Pushed commit ${commit.sha}: ${commit.message}")
        },

        ghTool(
            name = "github_pull_updates",
            description = "Pull text files from a GitHub repository branch into the active ATON CODE workspace and record .aton-github-sync.json.",
            category = GitHubOperationCategory.GITHUB_FILE_WRITE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "branch" to strProp("Branch")), listOf("owner", "repo", "branch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("branch").isNotBlank()) { "branch required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("branch")}") },
            summarize = { args -> "Pull snapshot from ${repoRef(args)}@${args.str("branch")} into workspace" }
        ) { args, context ->
            val storage = context.storage ?: error("No active ATON CODE project workspace attached.")
            val manifest = gh.commitManager.pullRepositorySnapshotToWorkspace(args.str("owner"), args.str("repo"), args.str("branch"), storage).getOrThrow()
            ok(name, "Pulled ${manifest.files.size} files from ${manifest.owner}/${manifest.repo}@${manifest.branch}", "Synced ${manifest.files.size} files at commit ${manifest.commitSha.take(7)}")
        },

        ghTool(
            name = "github_merge_branch",
            description = "Merge headBranch into baseBranch on GitHub (requires explicit user confirmation).",
            category = GitHubOperationCategory.GITHUB_MERGE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "baseBranch" to strProp("Target base branch"), "headBranch" to strProp("Source branch to merge"), "message" to strProp("Optional commit message")), listOf("owner", "repo", "baseBranch", "headBranch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("baseBranch").isNotBlank() && args.str("headBranch").isNotBlank()) { "baseBranch and headBranch required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("headBranch")}->${args.str("baseBranch")}") },
            summarize = { args -> "MERGE ${args.str("headBranch")} into ${args.str("baseBranch")} on ${repoRef(args)}" }
        ) { args, _ ->
            val res = gh.branchManager.mergeBranches(args.str("owner"), args.str("repo"), args.str("baseBranch"), args.str("headBranch"), args.str("message").ifBlank { null }).getOrThrow()
            ok(name, "Merged ${args.str("headBranch")} -> ${args.str("baseBranch")}", res.message.ifBlank { res.sha })
        },

        ghTool(
            name = "github_download_file_to_workspace",
            description = "Download a single text file from a GitHub repository into the active ATON CODE project workspace.",
            category = GitHubOperationCategory.GITHUB_FILE_WRITE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "remotePath" to strProp("Repository file path"), "branch" to strProp("Optional branch"), "localTargetPath" to strProp("Optional destination path in workspace")), listOf("owner", "repo", "remotePath")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("remotePath").isNotBlank()) { "remotePath required" } } },
            target = { args -> listOf(args.str("localTargetPath").ifBlank { args.str("remotePath") }) },
            summarize = { args -> "Download ${args.str("remotePath")} from ${repoRef(args)} to workspace" }
        ) { args, context ->
            val storage = context.storage ?: error("No active ATON CODE project workspace attached.")
            val remote = args.str("remotePath")
            val local = args.str("localTargetPath").ifBlank { remote }
            val savedPath = gh.fileManager.downloadFileToWorkspace(args.str("owner"), args.str("repo"), remote, args.str("branch").ifBlank { null }, storage, local).getOrThrow()
            ok(name, "Downloaded $remote -> $savedPath", "Saved remote file to local workspace path '$savedPath'", target = savedPath)
        }
    )

    fun writePrIssueReleaseTools(gh: GitHubRepository): List<GitHubAgentTool> = listOf(
        ghTool(
            name = "github_create_pull_request",
            description = "Open a new Pull Request on GitHub.",
            category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "title" to strProp("PR title"), "headBranch" to strProp("Head branch"), "baseBranch" to strProp("Base branch"), "body" to strProp("PR description"), "draft" to boolProp("Draft PR")), listOf("owner", "repo", "title", "headBranch", "baseBranch")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("title").isNotBlank() && args.str("headBranch").isNotBlank() && args.str("baseBranch").isNotBlank()) { "title, headBranch, baseBranch required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("headBranch")}->${args.str("baseBranch")}") },
            summarize = { args -> "Create PR '${args.str("title")}' (${args.str("headBranch")} -> ${args.str("baseBranch")})" }
        ) { args, _ ->
            val pr = gh.pullRequestManager.createPullRequest(args.str("owner"), args.str("repo"), args.str("title"), args.str("headBranch"), args.str("baseBranch"), args.str("body"), args.boolVal("draft") == true).getOrThrow()
            ok(name, "Created PR #${pr.number}", "PR #${pr.number}: ${pr.htmlUrl}")
        },

        ghTool(
            name = "github_comment_pull_request",
            description = "Add a comment to a GitHub Pull Request.",
            category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number"), "body" to strProp("Comment body")), listOf("owner", "repo", "number", "body")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0 && args.str("body").isNotBlank()) { "number and body required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Comment on PR #${args.intVal("number")}" }
        ) { args, _ ->
            val c = gh.pullRequestManager.addComment(args.str("owner"), args.str("repo"), args.intVal("number")!!, args.str("body")).getOrThrow()
            ok(name, "Commented on PR #${args.intVal("number")}", "Comment id=${c.id}")
        },

        ghTool(
            name = "github_update_pull_request",
            description = "Update a Pull Request state ('open' or 'closed').",
            category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number"), "state" to strProp("open or closed")), listOf("owner", "repo", "number", "state")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0 && args.str("state") in setOf("open", "closed")) { "Valid number and state ('open'|'closed') required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Set PR #${args.intVal("number")} state to ${args.str("state")}" }
        ) { args, _ ->
            val pr = gh.pullRequestManager.updatePullRequestState(args.str("owner"), args.str("repo"), args.intVal("number")!!, args.str("state")).getOrThrow()
            ok(name, "PR #${pr.number} state=${pr.state}", "Updated PR #${pr.number}: ${pr.htmlUrl}")
        },

        ghTool(
            name = "github_merge_pull_request",
            description = "Merge a Pull Request (merge, squash, or rebase; requires explicit user confirmation).",
            category = GitHubOperationCategory.GITHUB_MERGE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number"), "method" to strProp("merge, squash, or rebase"), "commitTitle" to strProp("Optional merge commit title")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "PR number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "MERGE PR #${args.intVal("number")} on ${repoRef(args)}" }
        ) { args, _ ->
            val method = runCatching { MergeMethod.valueOf(args.str("method").uppercase()) }.getOrDefault(MergeMethod.MERGE)
            val msg = gh.pullRequestManager.mergePullRequest(args.str("owner"), args.str("repo"), args.intVal("number")!!, method, args.str("commitTitle").ifBlank { null }).getOrThrow()
            ok(name, "Merged PR #${args.intVal("number")}", msg)
        },

        ghTool(
            name = "github_create_issue",
            description = "Create a new GitHub Issue.",
            category = GitHubOperationCategory.GITHUB_ISSUE_MANAGEMENT,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "title" to strProp("Issue title"), "body" to strProp("Issue description"), "labels" to strArrayProp("Optional labels"), "assignees" to strArrayProp("Optional assignees")), listOf("owner", "repo", "title")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("title").isNotBlank()) { "title required" } } },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "Create issue '${args.str("title")}' on ${repoRef(args)}" }
        ) { args, _ ->
            val issue = gh.issuesManager.createIssue(args.str("owner"), args.str("repo"), args.str("title"), args.str("body"), args.strList("labels"), args.strList("assignees")).getOrThrow()
            ok(name, "Created Issue #${issue.number}", "Issue #${issue.number}: ${issue.htmlUrl}")
        },

        ghTool(
            name = "github_update_issue",
            description = "Update title, body, labels, assignees, or state on an existing GitHub Issue.",
            category = GitHubOperationCategory.GITHUB_ISSUE_MANAGEMENT,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("Issue number"), "title" to strProp("Title"), "body" to strProp("Body"), "state" to strProp("open or closed"), "labels" to strArrayProp("Labels"), "assignees" to strArrayProp("Assignees")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "Issue number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Update Issue #${args.intVal("number")}" }
        ) { args, _ ->
            val updated = gh.issuesManager.updateIssue(
                args.str("owner"),
                args.str("repo"),
                args.intVal("number")!!,
                title = args.str("title").ifBlank { null },
                body = if (args.containsKey("body")) args.str("body") else null,
                state = args.str("state").ifBlank { null },
                labels = if (args.containsKey("labels")) args.strList("labels") else null,
                assignees = if (args.containsKey("assignees")) args.strList("assignees") else null
            ).getOrThrow()
            ok(name, "Updated Issue #${updated.number}", "State=${updated.state}")
        },

        ghTool(
            name = "github_comment_issue",
            description = "Add a comment to a GitHub Issue.",
            category = GitHubOperationCategory.GITHUB_ISSUE_MANAGEMENT,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("Issue number"), "body" to strProp("Comment text")), listOf("owner", "repo", "number", "body")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0 && args.str("body").isNotBlank()) { "number and body required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Comment on Issue #${args.intVal("number")}" }
        ) { args, _ ->
            val c = gh.issuesManager.addComment(args.str("owner"), args.str("repo"), args.intVal("number")!!, args.str("body")).getOrThrow()
            ok(name, "Commented on Issue #${args.intVal("number")}", "Comment id=${c.id}")
        },

        ghTool(
            name = "github_close_issue",
            description = "Close an open GitHub Issue.",
            category = GitHubOperationCategory.GITHUB_ISSUE_MANAGEMENT,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("Issue number")), listOf("owner", "repo", "number")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0) { "Issue number required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Close Issue #${args.intVal("number")} on ${repoRef(args)}" }
        ) { args, _ ->
            val closed = gh.issuesManager.updateIssue(args.str("owner"), args.str("repo"), args.intVal("number")!!, state = "closed").getOrThrow()
            ok(name, "Closed Issue #${closed.number}", "Issue #${closed.number} is ${closed.state}")
        },

        ghTool(
            name = "github_create_release",
            description = "Create a GitHub Release (and tag) — requires explicit user approval.",
            category = GitHubOperationCategory.GITHUB_RELEASE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "tagName" to strProp("Tag name"), "name" to strProp("Release title"), "body" to strProp("Release notes"), "targetCommitish" to strProp("Target branch or SHA"), "draft" to boolProp("Draft"), "prerelease" to boolProp("Pre-release")), listOf("owner", "repo", "tagName", "name")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("tagName").isNotBlank()) { "tagName required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("tagName")}") },
            summarize = { args -> "Create release '${args.str("tagName")}' on ${repoRef(args)}" }
        ) { args, _ ->
            val r = gh.releaseManager.createRelease(args.str("owner"), args.str("repo"), args.str("tagName"), args.str("name"), args.str("body"), args.str("targetCommitish"), args.boolVal("draft") == true, args.boolVal("prerelease") == true).getOrThrow()
            ok(name, "Created release ${r.tagName}", "Release ${r.tagName}: ${r.htmlUrl}")
        },

        ghTool(
            name = "github_request_pr_reviewers",
            description = "Request code review from specific GitHub usernames for a Pull Request.",
            category = GitHubOperationCategory.GITHUB_PULL_REQUEST,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "number" to intProp("PR number"), "reviewers" to strArrayProp("GitHub usernames")), listOf("owner", "repo", "number", "reviewers")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("number") ?: 0) > 0 && args.strList("reviewers").isNotEmpty()) { "Valid number and non-empty reviewers required" } } },
            target = { args -> listOf("${repoRef(args)}#${args.intVal("number")}") },
            summarize = { args -> "Request reviewers ${args.strList("reviewers")} for PR #${args.intVal("number")}" }
        ) { args, _ ->
            val pr = gh.pullRequestManager.requestReviewers(args.str("owner"), args.str("repo"), args.intVal("number")!!, args.strList("reviewers")).getOrThrow()
            ok(name, "Requested reviewers for PR #${pr.number}", "Requested: ${args.strList("reviewers").joinToString(", ")}")
        },

        ghTool(
            name = "github_delete_release",
            description = "Delete a published release from a GitHub repository (requires explicit user approval).",
            category = GitHubOperationCategory.GITHUB_RELEASE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "releaseId" to intProp("Release ID")), listOf("owner", "repo", "releaseId")),
            validate = { args -> requireRepo(args).mapCatching { require((args.intVal("releaseId") ?: 0) > 0) { "Valid releaseId required" } } },
            target = { args -> listOf("${repoRef(args)}:release:${args.intVal("releaseId")}") },
            summarize = { args -> "DELETE release #${args.intVal("releaseId")} in ${repoRef(args)}" }
        ) { args, _ ->
            gh.releaseManager.deleteRelease(args.str("owner"), args.str("repo"), args.intVal("releaseId")!!.toLong()).getOrThrow()
            ok(name, "Deleted release #${args.intVal("releaseId")}", "Release deleted")
        },

        ghTool(
            name = "github_create_tag",
            description = "Create a Git tag on a repository pointing to a commit SHA.",
            category = GitHubOperationCategory.GITHUB_RELEASE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "tagName" to strProp("Tag name"), "targetSha" to strProp("Commit SHA")), listOf("owner", "repo", "tagName", "targetSha")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("tagName").isNotBlank() && args.str("targetSha").isNotBlank()) { "tagName and targetSha required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("tagName")}") },
            summarize = { args -> "Create tag '${args.str("tagName")}' at ${args.str("targetSha").take(7)}" }
        ) { args, _ ->
            val tag = gh.releaseManager.createTag(args.str("owner"), args.str("repo"), args.str("tagName"), args.str("targetSha")).getOrThrow()
            ok(name, "Created tag ${tag.name}", "Tag ${tag.name} -> ${tag.commitSha}")
        },

        ghTool(
            name = "github_delete_tag",
            description = "Delete a Git tag from a GitHub repository (requires explicit user approval).",
            category = GitHubOperationCategory.GITHUB_RELEASE,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "tagName" to strProp("Tag name to delete")), listOf("owner", "repo", "tagName")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("tagName").isNotBlank()) { "tagName required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("tagName")}") },
            summarize = { args -> "DELETE tag '${args.str("tagName")}' in ${repoRef(args)}" }
        ) { args, _ ->
            gh.releaseManager.deleteTag(args.str("owner"), args.str("repo"), args.str("tagName")).getOrThrow()
            ok(name, "Deleted tag ${args.str("tagName")}", "Deleted refs/tags/${args.str("tagName")}")
        }
    )

    fun writeActionsTools(gh: GitHubRepository): List<GitHubAgentTool> = listOf(
        ghTool(
            name = "github_trigger_workflow",
            description = "Trigger a workflow_dispatch GitHub Actions workflow run (requires explicit approval).",
            category = GitHubOperationCategory.GITHUB_ACTIONS,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "workflowId" to strProp("Workflow ID or filename"), "ref" to strProp("Branch or tag ref")), listOf("owner", "repo", "workflowId", "ref")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("workflowId").isNotBlank() && args.str("ref").isNotBlank()) { "workflowId and ref required" } } },
            target = { args -> listOf("${repoRef(args)}:${args.str("workflowId")}@${args.str("ref")}") },
            summarize = { args -> "Trigger workflow '${args.str("workflowId")}' on ${args.str("ref")}" }
        ) { args, _ ->
            gh.actionsManager.triggerWorkflowDispatch(args.str("owner"), args.str("repo"), args.str("workflowId"), args.str("ref")).getOrThrow()
            ok(name, "Triggered workflow ${args.str("workflowId")}", "Dispatched ${args.str("workflowId")} on ref ${args.str("ref")}")
        },

        ghTool(
            name = "github_cancel_workflow_run",
            description = "Cancel an active GitHub Actions workflow run (requires explicit approval).",
            category = GitHubOperationCategory.GITHUB_ACTIONS,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "runId" to intProp("Workflow run ID")), listOf("owner", "repo", "runId")),
            validate = { args -> requireRepo(args).mapCatching { require((args.longVal("runId") ?: 0L) > 0L) { "runId required" } } },
            target = { args -> listOf("${repoRef(args)}/runs/${args.longVal("runId")}") },
            summarize = { args -> "Cancel workflow run ${args.longVal("runId")}" }
        ) { args, _ ->
            val runId = args.longVal("runId")!!
            gh.actionsManager.cancelWorkflowRun(args.str("owner"), args.str("repo"), runId).getOrThrow()
            ok(name, "Canceled run $runId", "Cancellation requested for workflow run $runId")
        },

        ghTool(
            name = "github_rerun_workflow_jobs",
            description = "Re-run failed jobs in a GitHub Actions workflow run.",
            category = GitHubOperationCategory.GITHUB_ACTIONS,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "runId" to intProp("Workflow run ID")), listOf("owner", "repo", "runId")),
            validate = { args -> requireRepo(args).mapCatching { require((args.longVal("runId") ?: 0L) > 0L) { "runId required" } } },
            target = { args -> listOf("${repoRef(args)}/runs/${args.longVal("runId")}") },
            summarize = { args -> "Re-run failed jobs for Actions run ${args.longVal("runId")}" }
        ) { args, _ ->
            val runId = args.longVal("runId")!!
            gh.actionsManager.rerunFailedJobs(args.str("owner"), args.str("repo"), runId).getOrThrow()
            ok(name, "Re-ran failed jobs for run $runId", "Re-run requested for workflow run $runId")
        }
    )

    fun writeGistTools(gh: GitHubRepository): List<GitHubAgentTool> = listOf(
        ghTool(
            name = "github_create_gist",
            description = "Create a GitHub Gist with a filename and content.",
            category = GitHubOperationCategory.GITHUB_FILE_WRITE,
            schema = schema(mapOf("description" to strProp("Gist description"), "filename" to strProp("Filename"), "content" to strProp("File content"), "isPublic" to boolProp("Public gist")), listOf("filename", "content")),
            validate = { args -> requireNonBlank(args, "filename") },
            target = { args -> listOf("gist:${args.str("filename")}") },
            summarize = { args -> "Create GitHub Gist '${args.str("filename")}'" }
        ) { args, _ ->
            val gist = gh.gistManager.createGist(args.str("description"), args.boolVal("isPublic") == true, mapOf(args.str("filename") to (args["content"]?.jsonPrimitive?.contentOrNull.orEmpty()))).getOrThrow()
            ok(name, "Created Gist ${gist.id}", "Gist ${gist.id}: ${gist.htmlUrl}")
        },

        ghTool(
            name = "github_delete_gist",
            description = "Delete a GitHub Gist permanently (requires explicit user approval).",
            category = GitHubOperationCategory.GITHUB_FILE_WRITE,
            schema = schema(mapOf("gistId" to strProp("Gist ID to delete")), listOf("gistId")),
            validate = { args -> requireNonBlank(args, "gistId") },
            target = { args -> listOf("gist:${args.str("gistId")}") },
            summarize = { args -> "DELETE Gist '${args.str("gistId")}'" }
        ) { args, _ ->
            gh.gistManager.deleteGist(args.str("gistId")).getOrThrow()
            ok(name, "Deleted Gist ${args.str("gistId")}", "Deleted gist")
        }
    )

    fun adminTools(gh: GitHubRepository): List<GitHubAgentTool> = listOf(
        ghTool(
            name = "github_update_repo_settings",
            description = "Modify repository description, homepage, default branch, or visibility (requires explicit approval).",
            category = GitHubOperationCategory.GITHUB_SETTINGS,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "description" to strProp("Description"), "homepage" to strProp("Homepage URL"), "isPrivate" to boolProp("Private visibility")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "Update repository settings for ${repoRef(args)}" }
        ) { args, _ ->
            val updated = gh.repositoryManager.updateRepositoryMetadata(
                args.str("owner"),
                args.str("repo"),
                description = if (args.containsKey("description")) args.str("description") else null,
                homepage = if (args.containsKey("homepage")) args.str("homepage") else null,
                isPrivate = args.boolVal("isPrivate")
            ).getOrThrow()
            ok(name, "Updated settings on ${updated.fullName}", "Private=${updated.isPrivate}, Default=${updated.defaultBranch}")
        },

        ghTool(
            name = "github_set_repo_topics",
            description = "Replace topic tags for a GitHub repository.",
            category = GitHubOperationCategory.GITHUB_SETTINGS,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "topics" to strArrayProp("Topic tags")), listOf("owner", "repo", "topics")),
            validate = { args -> requireRepo(args).mapCatching { require(args.strList("topics").isNotEmpty()) { "topics array required" } } },
            target = { args -> listOf(repoRef(args)) },
            summarize = { args -> "Update topics on ${repoRef(args)} to ${args.strList("topics")}" }
        ) { args, _ ->
            val topics = gh.repositoryManager.replaceRepositoryTopics(args.str("owner"), args.str("repo"), args.strList("topics")).getOrThrow()
            ok(name, "Updated topics on ${repoRef(args)}", "Topics: ${topics.joinToString(", ")}")
        },

        ghTool(
            name = "github_create_webhook",
            description = "Create an HTTPS repository webhook (requires explicit admin approval).",
            category = GitHubOperationCategory.GITHUB_ADMIN,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "payloadUrl" to strProp("HTTPS webhook URL"), "events" to strArrayProp("Event names (default push, pull_request)"), "active" to boolProp("Active flag")), listOf("owner", "repo", "payloadUrl")),
            validate = { args -> requireRepo(args).mapCatching { require(args.str("payloadUrl").startsWith("https://")) { "payloadUrl must start with https://" } } },
            target = { args -> listOf("${repoRef(args)}:webhook:${args.str("payloadUrl")}") },
            summarize = { args -> "Create webhook '${args.str("payloadUrl")}' on ${repoRef(args)}" }
        ) { args, _ ->
            val events = args.strList("events").ifEmpty { listOf("push", "pull_request") }
            val hook = gh.repositoryManager.createWebhook(args.str("owner"), args.str("repo"), args.str("payloadUrl"), events, args.boolVal("active") != false).getOrThrow()
            ok(name, "Created webhook #${hook.id}", "Webhook #${hook.id}: ${hook.configUrl} events=${hook.events.joinToString(",")}")
        },

        ghTool(
            name = "github_delete_webhook",
            description = "Delete a repository webhook permanently (requires explicit admin approval).",
            category = GitHubOperationCategory.GITHUB_ADMIN,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo"), "hookId" to intProp("Webhook ID")), listOf("owner", "repo", "hookId")),
            validate = { args -> requireRepo(args).mapCatching { require((args.longVal("hookId") ?: 0L) > 0L) { "Valid hookId required" } } },
            target = { args -> listOf("${repoRef(args)}:webhook:${args.longVal("hookId")}") },
            summarize = { args -> "DELETE webhook #${args.longVal("hookId")} on ${repoRef(args)}" }
        ) { args, _ ->
            val id = args.longVal("hookId")!!
            gh.repositoryManager.deleteWebhook(args.str("owner"), args.str("repo"), id).getOrThrow()
            ok(name, "Deleted webhook #$id", "Deleted webhook #$id on ${repoRef(args)}")
        }
    )

    fun adminReadTools(gh: GitHubRepository): List<GitHubAgentTool> = listOf(
        ghTool(
            name = "github_list_webhooks",
            description = "List configured webhooks on a GitHub repository (requires repository admin capability).",
            category = GitHubOperationCategory.GITHUB_READ,
            schema = schema(mapOf("owner" to strProp("Owner"), "repo" to strProp("Repo")), listOf("owner", "repo")),
            validate = { args -> requireRepo(args) },
            target = { args -> listOf("${repoRef(args)}:webhooks") },
            summarize = { args -> "List webhooks on ${repoRef(args)}" }
        ) { args, _ ->
            val hooks = gh.repositoryManager.listWebhooks(args.str("owner"), args.str("repo")).getOrThrow()
            val text = hooks.joinToString("\n") { "id=${it.id} active=${it.active} url=${it.configUrl} events=${it.events.joinToString(",")}" }.ifBlank { "No webhooks configured." }
            ok(name, "Listed ${hooks.size} webhooks", wrapUntrusted("webhooks", text))
        }
    )

    private fun requireRepo(args: JsonObject): Result<Unit> = runCatching {
        require(args.str("owner").isNotBlank() && args.str("repo").isNotBlank()) { "Both 'owner' and 'repo' are required." }
    }

    private fun requireNonBlank(args: JsonObject, key: String): Result<Unit> = runCatching {
        require(args.str(key).isNotBlank()) { "'$key' is required." }
    }

    private fun repoRef(args: JsonObject): String = "${args.str("owner")}/${args.str("repo")}"

    private fun ok(name: String, summary: String, output: String, target: String? = null) =
        AgentToolResult(name, true, summary, output, targetPath = target)

    private class GhToolScope(val name: String)

    private inline fun ghTool(
        name: String,
        description: String,
        category: GitHubOperationCategory,
        schema: JsonObject,
        crossinline validate: (JsonObject) -> Result<Unit> = { Result.success(Unit) },
        crossinline target: (JsonObject) -> List<String>,
        crossinline summarize: (JsonObject) -> String,
        crossinline preview: (JsonObject) -> FileDiffSummary? = { null },
        crossinline exec: suspend GhToolScope.(JsonObject, AgentExecutionContext) -> AgentToolResult
    ): GitHubAgentTool {
        val scope = GhToolScope(name)
        return object : GitHubAgentTool {
            override val name = name
            override val description = description
            override val githubCategory = category
            override val parametersSchema = schema
            override fun validateArguments(args: JsonObject): Result<Unit> = validate(args)
            override fun extractTargetPaths(args: JsonObject): List<String> = target(args)
            override fun summarizeCall(args: JsonObject): String = summarize(args)
            override suspend fun previewDiff(args: JsonObject, context: AgentExecutionContext): FileDiffSummary? = preview(args)
            override suspend fun execute(args: JsonObject, context: AgentExecutionContext): AgentToolResult = scope.exec(args, context)
        }
    }
}
