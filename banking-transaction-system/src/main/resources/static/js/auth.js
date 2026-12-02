
document.addEventListener("DOMContentLoaded", function () {

    document.querySelectorAll(".password-toggle").forEach(function (button) {
        button.addEventListener("click", function () {
            const input = document.getElementById(button.dataset.target);
            if (!input) return;
            const isHidden = input.type === "password";
            input.type = isHidden ? "text" : "password";
            button.setAttribute("aria-label", isHidden ? "Hide password" : "Show password");
            const icon = button.querySelector("i");
            if (icon) {
                icon.className = isHidden ? "fa-regular fa-eye-slash" : "fa-regular fa-eye";
            }
        });
    });

    const loginForm = document.getElementById("login-form");
    const signupForm = document.getElementById("signup-form");

    const messageBox = document.getElementById("auth-message");

    function showMessage(message, type) {

        messageBox.textContent = message;

        messageBox.className = `alert alert-${type}`;

        messageBox.hidden = false;
    }

    function getPayload(form) {

        return Object.fromEntries(
            new FormData(form).entries()
        );
    }

    // LOGIN
    if (loginForm) {

        loginForm.addEventListener("submit", async function (event) {

            event.preventDefault();

            const button = document.getElementById("login-button");

            button.disabled = true;
            button.textContent = "Signing in...";

            try {

                const result = await Api.post(
                    API_CONFIG.endpoints.auth.login,
                    getPayload(loginForm)
                );

                showMessage("Login successful!", "success");

                if (result.role === "ADMIN") {

                    window.location.replace("/Index.html");

                } else {

                    window.location.replace("/customer-home.html");

                }

            } catch (error) {

                showMessage(error.message, "danger");

            } finally {

                button.disabled = false;
                button.textContent = "Sign In";

            }

        });

    }

    // SIGNUP
    if (signupForm) {

        signupForm.addEventListener("submit", async function (event) {

            event.preventDefault();

            const button = document.getElementById("signup-button");

            button.disabled = true;
            button.textContent = "Creating account...";

            try {

                await Api.post(
                    API_CONFIG.endpoints.auth.signup,
                    getPayload(signupForm)
                );

                showMessage(
                    "Registration successful! Please login.",
                    "success"
                );

                signupForm.reset();

                setTimeout(function () {

                    window.location.href = "/login.html";

                }, 1200);

            } catch (error) {

                showMessage(error.message, "danger");

            } finally {

                button.disabled = false;
                button.textContent = "Create Account";

            }

        });

    }

});
